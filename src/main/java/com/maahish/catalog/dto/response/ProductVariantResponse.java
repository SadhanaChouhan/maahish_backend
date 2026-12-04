package com.maahish.catalog.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductVariantResponse {

    private Long id;
    private String colorName;
    private String sku;
    private BigDecimal price;
    private BigDecimal priceOverride;
    private BigDecimal sellingPrice;
    private Integer stockQuantity;
    private Integer availableStock;
    private Boolean active;
    private List<ProductImageResponse> images;
}
