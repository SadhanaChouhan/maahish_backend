package com.maahish.catalog.util;

import com.maahish.catalog.dto.response.ProductImageResponse;
import com.maahish.catalog.dto.response.ProductSummaryResponse;
import com.maahish.catalog.dto.response.ProductVariantResponse;
import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.ProductImage;
import com.maahish.catalog.entity.ProductVariant;

import java.util.Comparator;
import java.util.List;

public final class ProductVariantViews {

    private ProductVariantViews() {
    }

    public static void enrichSummary(Product product, ProductSummaryResponse response) {
        List<ProductVariant> active = VariantPricing.activeVariants(product);
        response.setVariantCount(active.size());
        response.setColors(active.stream().map(ProductVariant::getColorName).toList());
        ProductVariant sellable = VariantPricing.defaultSellable(product);
        response.setDefaultVariantId(sellable != null ? sellable.getId() : null);
        if (response.getPrimaryImageUrl() == null && sellable != null) {
            response.setPrimaryImageUrl(VariantPricing.primaryImageUrl(sellable));
        }
    }

    public static List<ProductVariantResponse> toResponses(Product product) {
        if (product.getVariants() == null || product.getVariants().isEmpty()) {
            return List.of();
        }
        return product.getVariants().stream()
                .sorted(Comparator
                        .comparing((ProductVariant variant) -> !Boolean.TRUE.equals(variant.getActive()))
                        .thenComparing(variant -> variant.getColorName() == null ? "" : variant.getColorName(),
                                String.CASE_INSENSITIVE_ORDER))
                .map(variant -> toResponse(product, variant))
                .toList();
    }

    public static ProductVariantResponse toResponse(Product product, ProductVariant variant) {
        return ProductVariantResponse.builder()
                .id(variant.getId())
                .colorName(variant.getColorName())
                .sku(variant.getSku())
                .price(VariantPricing.listPrice(product, variant))
                .priceOverride(variant.getPrice())
                .sellingPrice(VariantPricing.sellingPrice(product, variant))
                .stockQuantity(variant.getStockQuantity())
                .availableStock(VariantPricing.available(variant))
                .active(Boolean.TRUE.equals(variant.getActive()))
                .images(toImageResponses(variant.getImages()))
                .build();
    }

    private static List<ProductImageResponse> toImageResponses(List<ProductImage> images) {
        if (images == null || images.isEmpty()) {
            return List.of();
        }
        return images.stream()
                .sorted(Comparator.comparing(image -> image.getSortOrder() == null ? 0 : image.getSortOrder()))
                .map(image -> ProductImageResponse.builder()
                        .id(image.getId())
                        .imageUrl(image.getImageUrl())
                        .imagePublicId(image.getImagePublicId())
                        .isPrimary(image.getIsPrimary())
                        .sortOrder(image.getSortOrder())
                        .build())
                .toList();
    }
}
