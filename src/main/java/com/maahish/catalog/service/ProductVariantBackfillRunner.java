package com.maahish.catalog.service;

import com.maahish.cart.entity.CartItem;
import com.maahish.cart.repository.CartItemRepository;
import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.ProductImage;
import com.maahish.catalog.entity.ProductVariant;
import com.maahish.catalog.repository.ProductRepository;
import com.maahish.catalog.util.VariantPricing;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;

@Component
@Order(100)
@RequiredArgsConstructor
@Slf4j
public class ProductVariantBackfillRunner implements ApplicationRunner {

    private final ProductRepository productRepository;
    private final CartItemRepository cartItemRepository;
    private final JdbcTemplate jdbcTemplate;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int created = backfillProducts();
        int carts = backfillCartItems();
        dropIndexIfExists("cart_items", "uk_cart_product");
        log.info("Product variant backfill finished. defaultVariantsCreated={} cartItemsLinked={}", created, carts);
    }

    private int backfillProducts() {
        List<Product> products = productRepository.findAll();
        int created = 0;
        for (Product product : products) {
            if (product.getVariants() != null && !product.getVariants().isEmpty()) {
                continue;
            }
            String colorName = StringUtils.hasText(product.getColor()) ? product.getColor().trim() : "Default";
            if (colorName.length() > 50) {
                colorName = colorName.substring(0, 50);
            }
            ProductVariant variant = ProductVariant.builder()
                    .product(product)
                    .colorName(colorName)
                    .sku(buildSku(product, colorName))
                    .stockQuantity(product.getStock() != null ? product.getStock() : 0)
                    .reservedStock(product.getReservedStock() != null ? product.getReservedStock() : 0)
                    .active(true)
                    .build();
            product.getVariants().add(variant);
            if (product.getImages() != null) {
                for (ProductImage image : product.getImages()) {
                    image.setVariant(variant);
                    variant.getImages().add(image);
                }
            }
            product.setColor(colorName);
            created++;
        }
        if (created > 0) {
            productRepository.saveAll(products);
            productRepository.flush();
        }
        return created;
    }

    private int backfillCartItems() {
        List<CartItem> items = cartItemRepository.findByVariantIsNull();
        int linked = 0;
        for (CartItem item : items) {
            Product product = item.getProduct();
            if (product == null) {
                continue;
            }
            ProductVariant variant = VariantPricing.defaultSellable(product);
            if (variant == null && product.getVariants() != null && !product.getVariants().isEmpty()) {
                variant = product.getVariants().get(0);
            }
            if (variant == null) {
                continue;
            }
            item.setVariant(variant);
            linked++;
        }
        if (linked > 0) {
            cartItemRepository.saveAll(items);
        }
        return linked;
    }

    private String buildSku(Product product, String colorName) {
        String colorSlug = colorName.replaceAll("[^A-Za-z0-9]+", "").toUpperCase(Locale.ROOT);
        if (colorSlug.isEmpty()) {
            colorSlug = "COLOR";
        }
        if (colorSlug.length() > 20) {
            colorSlug = colorSlug.substring(0, 20);
        }
        String code = StringUtils.hasText(product.getProductCode()) ? product.getProductCode() : "PRD" + product.getId();
        String sku = code + "-" + colorSlug;
        if (sku.length() > 80) {
            sku = sku.substring(0, 80);
        }
        return sku;
    }

    private void dropIndexIfExists(String table, String index) {
        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM information_schema.statistics
                WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?
                """,
                Integer.class,
                table,
                index);
        if (count != null && count > 0) {
            jdbcTemplate.execute("ALTER TABLE " + table + " DROP INDEX " + index);
            log.info("Dropped legacy index {}.{}", table, index);
        }
    }
}
