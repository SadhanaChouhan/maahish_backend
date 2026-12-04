package com.maahish.catalog.service;

import com.maahish.common.exception.BadRequestException;
import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.ProductVariant;
import com.maahish.catalog.repository.ProductRepository;
import com.maahish.catalog.repository.ProductVariantRepository;
import com.maahish.catalog.util.VariantPricing;
import com.maahish.catalog.enums.ProductStatus;
import com.maahish.common.exception.ResourceNotFoundException;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductStockService {

    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;

    public static int availableStock(Product product) {
        int stock = product.getStock() != null ? product.getStock() : 0;
        int reserved = product.getReservedStock() != null ? product.getReservedStock() : 0;
        return Math.max(0, stock - reserved);
    }

    @Transactional
    public Product reserveStock(Long productId, int quantity) {
        Product product = loadForUpdate(productId);
        assertActive(product);
        if (quantity <= 0) {
            throw new BadRequestException("Invalid quantity for stock reservation");
        }
        int available = availableStock(product);
        if (available < quantity) {
            throw new BadRequestException("Insufficient stock for " + product.getName()
                    + ". Available: " + available);
        }
        product.setReservedStock(product.getReservedStock() + quantity);
        return productRepository.save(product);
    }

    @Transactional
    public Product releaseReservation(Long productId, int quantity) {
        if (quantity <= 0) {
            return productRepository.findById(productId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        }
        Product product = loadForUpdate(productId);
        int reserved = product.getReservedStock() != null ? product.getReservedStock() : 0;
        product.setReservedStock(Math.max(0, reserved - quantity));
        return productRepository.save(product);
    }

    @Transactional
    public Product fulfillReservedStock(Long productId, int quantity) {
        Product product = loadForUpdate(productId);
        assertActive(product);
        if (quantity <= 0) {
            throw new BadRequestException("Invalid quantity for stock fulfillment");
        }
        if (product.getStock() < quantity) {
            throw new BadRequestException("Insufficient stock for " + product.getName()
                    + ". Available: " + product.getStock());
        }
        int reserved = product.getReservedStock() != null ? product.getReservedStock() : 0;
        product.setReservedStock(Math.max(0, reserved - Math.min(reserved, quantity)));
        product.setStock(product.getStock() - quantity);
        return productRepository.save(product);
    }

    @Transactional
    public Product deductStock(Long productId, int quantity) {
        Product product = loadForUpdate(productId);
        assertActive(product);
        if (product.getStock() < quantity) {
            throw new BadRequestException("Insufficient stock for " + product.getName()
                    + ". Available: " + product.getStock());
        }
        product.setStock(product.getStock() - quantity);
        return productRepository.save(product);
    }

    @Transactional
    public Product restoreStock(Long productId, int quantity) {
        Product product = loadForUpdate(productId);
        product.setStock(product.getStock() + quantity);
        return productRepository.save(product);
    }

    @Transactional
    public void syncAggregate(Product product) {
        if (product.getVariants() == null || product.getVariants().isEmpty()) {
            return;
        }
        int stock = 0;
        int reserved = 0;
        for (ProductVariant variant : VariantPricing.activeVariants(product)) {
            stock += variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
            reserved += variant.getReservedStock() != null ? variant.getReservedStock() : 0;
        }
        product.setStock(stock);
        product.setReservedStock(reserved);
    }

    @Transactional
    public ProductVariant reserveVariantStock(Long variantId, int quantity) {
        return updateVariantStock(variantId, quantity, StockOp.RESERVE);
    }

    @Transactional
    public ProductVariant releaseVariantReservation(Long variantId, int quantity) {
        return updateVariantStock(variantId, quantity, StockOp.RELEASE);
    }

    @Transactional
    public ProductVariant fulfillVariantReservedStock(Long variantId, int quantity) {
        return updateVariantStock(variantId, quantity, StockOp.FULFILL);
    }

    @Transactional
    public ProductVariant restoreVariantStock(Long variantId, int quantity) {
        return updateVariantStock(variantId, quantity, StockOp.RESTORE);
    }

    private ProductVariant updateVariantStock(Long variantId, int quantity, StockOp operation) {
        ProductVariant peek = productVariantRepository.findById(variantId)
                .orElseThrow(() -> new ResourceNotFoundException("Colour variant not found"));
        Product product = loadForUpdate(peek.getProduct().getId());
        ProductVariant variant = productVariantRepository.findByIdForUpdate(variantId)
                .orElseThrow(() -> new ResourceNotFoundException("Colour variant not found"));
        if (quantity <= 0) {
            throw new BadRequestException("Invalid quantity");
        }
        int stock = variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
        int reserved = variant.getReservedStock() != null ? variant.getReservedStock() : 0;
        String label = product.getName() + " (" + variant.getColorName() + ")";
        switch (operation) {
            case RESERVE -> {
                assertPurchasable(product, variant);
                int available = VariantPricing.available(variant);
                if (available < quantity) {
                    throw new BadRequestException("Insufficient stock for " + label + ". Available: " + available);
                }
                variant.setReservedStock(reserved + quantity);
            }
            case RELEASE -> variant.setReservedStock(Math.max(0, reserved - quantity));
            case FULFILL -> {
                assertPurchasable(product, variant);
                if (stock < quantity) {
                    throw new BadRequestException("Insufficient stock for " + label + ". Available: " + stock);
                }
                variant.setReservedStock(Math.max(0, reserved - Math.min(reserved, quantity)));
                variant.setStockQuantity(stock - quantity);
            }
            case RESTORE -> variant.setStockQuantity(stock + quantity);
            default -> throw new BadRequestException("Unsupported stock operation");
        }
        productVariantRepository.save(variant);
        syncAggregate(product);
        productRepository.save(product);
        return variant;
    }

    private void assertPurchasable(Product product, ProductVariant variant) {
        assertActive(product);
        if (!Boolean.TRUE.equals(variant.getActive())) {
            throw new BadRequestException("Selected colour is not available: " + variant.getColorName());
        }
    }

    private enum StockOp {
        RESERVE, RELEASE, FULFILL, RESTORE
    }

    private Product loadForUpdate(Long productId) {
        return productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
    }

    private void assertActive(Product product) {
        if (product.getStatus() != ProductStatus.ACTIVE) {
            throw new BadRequestException("Product is not available: " + product.getName());
        }
    }
}
