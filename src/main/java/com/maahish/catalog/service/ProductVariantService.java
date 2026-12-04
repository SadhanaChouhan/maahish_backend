package com.maahish.catalog.service;

import com.maahish.catalog.dto.request.ProductImageRequest;
import com.maahish.catalog.dto.request.ProductRequest;
import com.maahish.catalog.dto.request.ProductVariantRequest;
import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.ProductImage;
import com.maahish.catalog.entity.ProductVariant;
import com.maahish.catalog.repository.ProductRepository;
import com.maahish.catalog.repository.ProductVariantRepository;
import com.maahish.catalog.util.VariantPricing;
import com.maahish.common.exception.BadRequestException;
import com.maahish.common.exception.ResourceNotFoundException;
import com.maahish.infrastructure.storage.service.CloudinaryService;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ProductVariantService {

    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductStockService productStockService;
    private final CloudinaryService cloudinaryService;

    @Transactional
    public void applyCatalogUpdate(Product product, ProductRequest request) {
        if (request.getVariants() != null && !request.getVariants().isEmpty()) {
            syncExplicitVariants(product, request.getVariants());
            return;
        }
        if (request.getVariants() != null) {
            throw new BadRequestException("Add at least one colour variant");
        }
        applyLegacySingleVariant(product, request);
    }

    @Transactional
    public Product setVariantActive(Long productId, Long variantId, boolean active) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        ProductVariant variant = product.getVariants().stream()
                .filter(item -> variantId.equals(item.getId()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Colour variant not found"));
        variant.setActive(active);
        alignPrimaryColor(product);
        productStockService.syncAggregate(product);
        return productRepository.save(product);
    }

    @Transactional
    public void applyStockUpdate(Product product, int stock) {
        List<ProductVariant> active = VariantPricing.activeVariants(product);
        if (active.isEmpty()) {
            if (product.getVariants() == null || product.getVariants().isEmpty()) {
                product.setStock(stock);
                return;
            }
            product.getVariants().get(0).setStockQuantity(stock);
            product.getVariants().get(0).setActive(true);
        } else if (active.size() == 1) {
            active.get(0).setStockQuantity(stock);
        } else {
            ProductVariant target = active.stream()
                    .filter(variant -> variant.getColorName() != null
                            && variant.getColorName().equalsIgnoreCase(product.getColor()))
                    .findFirst()
                    .orElse(active.get(0));
            target.setStockQuantity(stock);
        }
        productStockService.syncAggregate(product);
    }

    private void syncExplicitVariants(Product product, List<ProductVariantRequest> requests) {
        Set<String> seenColors = new HashSet<>();
        List<ProductVariant> touched = new ArrayList<>();
        List<VariantImagePlan> plans = new ArrayList<>();

        for (ProductVariantRequest request : requests) {
            String colorName = normalizeColor(request.getColorName());
            if (!seenColors.add(colorName.toLowerCase(Locale.ROOT))) {
                throw new BadRequestException("Duplicate colour: " + colorName);
            }
            if (request.getImages() == null || request.getImages().stream().noneMatch(this::hasImageUrl)) {
                throw new BadRequestException("Upload at least one image for " + colorName);
            }
            ProductVariant variant = findOrCreate(product, request, colorName);
            variant.setColorName(colorName);
            variant.setStockQuantity(request.getStockQuantity());
            variant.setPrice(request.getPrice());
            variant.setActive(request.getActive() == null || Boolean.TRUE.equals(request.getActive()));
            if (!StringUtils.hasText(variant.getSku())) {
                variant.setSku(generateSku(product, colorName));
            }
            touched.add(variant);
            plans.add(new VariantImagePlan(variant, request.getImages()));
        }

        for (ProductVariant existing : product.getVariants()) {
            if (!touched.contains(existing)) {
                existing.setActive(false);
            }
        }
        if (touched.stream().noneMatch(variant -> Boolean.TRUE.equals(variant.getActive()))) {
            throw new BadRequestException("At least one active colour variant is required");
        }
        syncImages(product, touched, plans);
        alignPrimaryColor(product);
        productStockService.syncAggregate(product);
    }

    private void applyLegacySingleVariant(Product product, ProductRequest request) {
        List<ProductVariant> active = VariantPricing.activeVariants(product);
        if (active.size() > 1) {
            alignPrimaryColor(product);
            productStockService.syncAggregate(product);
            return;
        }
        if (request.getImages() != null) {
            syncLegacyImages(product, request.getImages());
        }
        String colorName = normalizeColor(StringUtils.hasText(request.getColor()) ? request.getColor() : "Default");
        ProductVariant variant = active.isEmpty()
                ? findInactiveByColor(product, colorName)
                : active.get(0);
        if (variant == null) {
            variant = ProductVariant.builder()
                    .product(product)
                    .colorName(colorName)
                    .sku(generateSku(product, colorName))
                    .stockQuantity(request.getStock() != null ? request.getStock() : 0)
                    .reservedStock(product.getReservedStock() != null ? product.getReservedStock() : 0)
                    .active(true)
                    .build();
            product.getVariants().add(variant);
        } else {
            variant.setColorName(colorName);
            variant.setStockQuantity(request.getStock() != null ? request.getStock() : 0);
            variant.setPrice(null);
            variant.setActive(true);
            if (!StringUtils.hasText(variant.getSku())) {
                variant.setSku(generateSku(product, colorName));
            }
        }
        assignImages(variant, product.getImages());
        product.setColor(colorName);
        productStockService.syncAggregate(product);
    }

    private ProductVariant findOrCreate(Product product, ProductVariantRequest request, String colorName) {
        if (request.getId() != null) {
            return product.getVariants().stream()
                    .filter(variant -> request.getId().equals(variant.getId()))
                    .findFirst()
                    .orElseThrow(() -> new BadRequestException("Colour variant not found"));
        }
        ProductVariant byColor = product.getVariants().stream()
                .filter(variant -> colorName.equalsIgnoreCase(variant.getColorName()))
                .findFirst()
                .orElse(null);
        if (byColor != null) {
            return byColor;
        }
        ProductVariant created = ProductVariant.builder()
                .product(product)
                .colorName(colorName)
                .sku(generateSku(product, colorName))
                .stockQuantity(0)
                .reservedStock(0)
                .active(true)
                .build();
        product.getVariants().add(created);
        return created;
    }

    private ProductVariant findInactiveByColor(Product product, String colorName) {
        if (product.getVariants() == null) {
            return null;
        }
        return product.getVariants().stream()
                .filter(variant -> colorName.equalsIgnoreCase(variant.getColorName()))
                .findFirst()
                .orElse(null);
    }

    private void alignPrimaryColor(Product product) {
        ProductVariant primary = VariantPricing.defaultSellable(product);
        if (primary == null && product.getVariants() != null && !product.getVariants().isEmpty()) {
            primary = product.getVariants().get(0);
        }
        if (primary != null) {
            product.setColor(primary.getColorName());
        }
    }

    private void syncImages(Product product, List<ProductVariant> touched, List<VariantImagePlan> plans) {
        Set<String> retained = new HashSet<>();
        for (VariantImagePlan plan : plans) {
            for (ProductImageRequest imageRequest : plan.images()) {
                if (hasImageUrl(imageRequest)) {
                    retained.add(imageRequest.getImageUrl().trim());
                }
            }
        }
        for (ProductImage existing : product.getImages()) {
            if (existing.getVariant() != null && !touched.contains(existing.getVariant())
                    && existing.getImageUrl() != null) {
                retained.add(existing.getImageUrl());
            }
        }

        List<ProductImage> existingImages = new ArrayList<>(product.getImages());
        for (ProductImage existing : existingImages) {
            if (!retained.contains(existing.getImageUrl())) {
                cloudinaryService.deleteImage(existing.getImagePublicId());
                product.getImages().remove(existing);
                if (existing.getVariant() != null && existing.getVariant().getImages() != null) {
                    existing.getVariant().getImages().remove(existing);
                }
            }
        }

        Map<String, ProductImage> byUrl = new LinkedHashMap<>();
        for (ProductImage image : product.getImages()) {
            if (image.getImageUrl() != null) {
                byUrl.putIfAbsent(image.getImageUrl(), image);
            }
        }

        for (VariantImagePlan plan : plans) {
            int order = 0;
            boolean primaryAssigned = false;
            for (ProductImageRequest imageRequest : plan.images()) {
                if (!hasImageUrl(imageRequest)) {
                    continue;
                }
                String url = imageRequest.getImageUrl().trim();
                boolean primary = imageRequest.getIsPrimary() != null
                        ? imageRequest.getIsPrimary()
                        : !primaryAssigned;
                if (primary) {
                    primaryAssigned = true;
                }
                int sortOrder = imageRequest.getSortOrder() != null ? imageRequest.getSortOrder() : order;
                ProductImage image = byUrl.get(url);
                if (image == null) {
                    image = ProductImage.builder()
                            .product(product)
                            .variant(plan.variant())
                            .imageUrl(url)
                            .imagePublicId(resolveImagePublicId(imageRequest, existingImages))
                            .isPrimary(primary)
                            .sortOrder(sortOrder)
                            .build();
                    product.getImages().add(image);
                    plan.variant().getImages().add(image);
                    byUrl.put(url, image);
                } else {
                    if (image.getVariant() != null && image.getVariant() != plan.variant()
                            && image.getVariant().getImages() != null) {
                        image.getVariant().getImages().remove(image);
                    }
                    image.setVariant(plan.variant());
                    image.setIsPrimary(primary);
                    image.setSortOrder(sortOrder);
                    if (image.getImagePublicId() == null) {
                        image.setImagePublicId(resolveImagePublicId(imageRequest, existingImages));
                    }
                    if (!plan.variant().getImages().contains(image)) {
                        plan.variant().getImages().add(image);
                    }
                }
                order++;
            }
        }
    }

    private void syncLegacyImages(Product product, List<ProductImageRequest> imageRequests) {
        List<ProductImage> existingImages = new ArrayList<>(product.getImages());
        Set<String> retainedUrls = new HashSet<>();
        for (ProductImageRequest imageRequest : imageRequests) {
            if (hasImageUrl(imageRequest)) {
                retainedUrls.add(imageRequest.getImageUrl().trim());
            }
        }
        for (ProductImage existing : existingImages) {
            if (!retainedUrls.contains(existing.getImageUrl())) {
                cloudinaryService.deleteImage(existing.getImagePublicId());
            }
        }
        product.getImages().clear();
        int order = 0;
        for (ProductImageRequest imageRequest : imageRequests) {
            if (!hasImageUrl(imageRequest)) {
                continue;
            }
            ProductImage image = ProductImage.builder()
                    .product(product)
                    .imageUrl(imageRequest.getImageUrl().trim())
                    .imagePublicId(resolveImagePublicId(imageRequest, existingImages))
                    .isPrimary(imageRequest.getIsPrimary() != null ? imageRequest.getIsPrimary() : order == 0)
                    .sortOrder(imageRequest.getSortOrder() != null ? imageRequest.getSortOrder() : order)
                    .build();
            product.getImages().add(image);
            order++;
        }
    }

    private void assignImages(ProductVariant variant, List<ProductImage> images) {
        if (images == null) {
            return;
        }
        for (ProductImage image : images) {
            image.setVariant(variant);
            if (!variant.getImages().contains(image)) {
                variant.getImages().add(image);
            }
        }
    }

    private String resolveImagePublicId(ProductImageRequest request, List<ProductImage> existingImages) {
        if (StringUtils.hasText(request.getImagePublicId())) {
            return request.getImagePublicId().trim();
        }
        if (request.getImageUrl() == null) {
            return null;
        }
        for (ProductImage existing : existingImages) {
            if (request.getImageUrl().trim().equals(existing.getImageUrl()) && existing.getImagePublicId() != null) {
                return existing.getImagePublicId();
            }
        }
        return cloudinaryService.extractPublicIdFromUrl(request.getImageUrl());
    }

    private String generateSku(Product product, String colorName) {
        String colorSlug = colorName.replaceAll("[^A-Za-z0-9]+", "").toUpperCase(Locale.ROOT);
        if (colorSlug.isEmpty()) {
            colorSlug = "COLOR";
        }
        if (colorSlug.length() > 20) {
            colorSlug = colorSlug.substring(0, 20);
        }
        String code = StringUtils.hasText(product.getProductCode()) ? product.getProductCode() : "PRD";
        String prefix = code + "-" + colorSlug;
        if (prefix.length() > 70) {
            prefix = prefix.substring(0, 70);
        }
        String sku = prefix;
        int suffix = 1;
        while (productVariantRepository.existsBySku(sku)) {
            sku = prefix + "-" + suffix++;
        }
        return sku;
    }

    private String normalizeColor(String colorName) {
        if (!StringUtils.hasText(colorName)) {
            throw new BadRequestException("Colour name is required");
        }
        String trimmed = colorName.trim();
        if (trimmed.length() > 50) {
            throw new BadRequestException("Colour name must be 50 characters or fewer");
        }
        return trimmed;
    }

    private boolean hasImageUrl(ProductImageRequest request) {
        return request != null && StringUtils.hasText(request.getImageUrl());
    }

    private record VariantImagePlan(ProductVariant variant, List<ProductImageRequest> images) {
    }
}
