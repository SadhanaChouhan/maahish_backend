package com.maahish.catalog.util;

import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.ProductImage;
import com.maahish.catalog.entity.ProductVariant;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.List;

public final class VariantPricing {

    private VariantPricing() {
    }

    public static BigDecimal listPrice(Product product, ProductVariant variant) {
        if (variant != null && variant.getPrice() != null) {
            return variant.getPrice();
        }
        return product.getPrice();
    }

    public static BigDecimal sellingPrice(Product product, ProductVariant variant) {
        return applyDiscount(listPrice(product, variant), product.getDiscount());
    }

    public static BigDecimal applyDiscount(BigDecimal price, BigDecimal discount) {
        if (price == null) {
            return BigDecimal.ZERO;
        }
        if (discount == null || discount.compareTo(BigDecimal.ZERO) == 0) {
            return price;
        }
        BigDecimal discountAmount = price.multiply(discount)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return price.subtract(discountAmount);
    }

    public static int available(ProductVariant variant) {
        int stock = variant.getStockQuantity() != null ? variant.getStockQuantity() : 0;
        int reserved = variant.getReservedStock() != null ? variant.getReservedStock() : 0;
        return Math.max(0, stock - reserved);
    }

    public static boolean isActive(ProductVariant variant) {
        return variant != null && Boolean.TRUE.equals(variant.getActive());
    }

    public static List<ProductVariant> activeVariants(Product product) {
        if (product.getVariants() == null) {
            return List.of();
        }
        return product.getVariants().stream().filter(VariantPricing::isActive).toList();
    }

    public static ProductVariant defaultSellable(Product product) {
        List<ProductVariant> active = activeVariants(product);
        if (active.isEmpty()) {
            return null;
        }
        return active.stream()
                .filter(variant -> available(variant) > 0)
                .findFirst()
                .orElse(active.get(0));
    }

    public static String primaryImageUrl(ProductVariant variant) {
        if (variant == null || variant.getImages() == null || variant.getImages().isEmpty()) {
            return null;
        }
        return variant.getImages().stream()
                .filter(image -> Boolean.TRUE.equals(image.getIsPrimary()))
                .findFirst()
                .or(() -> variant.getImages().stream()
                        .min(Comparator.comparing(image -> image.getSortOrder() == null ? 0 : image.getSortOrder())))
                .map(ProductImage::getImageUrl)
                .orElse(null);
    }
}
