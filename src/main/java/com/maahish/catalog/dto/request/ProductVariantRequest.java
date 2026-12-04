package com.maahish.catalog.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class ProductVariantRequest {

    private Long id;

    @NotBlank(message = "Colour name is required")
    private String colorName;

    @NotNull(message = "Variant stock is required")
    @Min(value = 0, message = "Variant stock cannot be negative")
    private Integer stockQuantity;

    @DecimalMin(value = "0.01", message = "Variant price must be greater than 0")
    private BigDecimal price;

    private Boolean active;

    @Valid
    private List<ProductImageRequest> images;
}
