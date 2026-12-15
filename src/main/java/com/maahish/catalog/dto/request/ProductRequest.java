package com.maahish.catalog.dto.request;

import com.maahish.catalog.entity.Product;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class ProductRequest {

    @NotBlank(message = "Product name is required")
    private String name;

    private String description;

    @NotNull(message = "Price is required")
    @DecimalMin(value = "1500", message = "Price must be greater than 0")
    private BigDecimal price;

    @DecimalMin(value = "0.00", message = "Discount cannot be negative")
    @DecimalMax(value = "100.00")
    private BigDecimal discount;

    @NotNull(message = "Stock is required")
    @Min(value = 1, message = "Stock cannot be negative")
    private Integer stock;

    private Long categoryId;

    private Long fabricTypeId;
    private String color;
    private String occasion;
    private String videoUrl;
    private String image360Url;
    private Boolean bestSeller;
    private Boolean latestArrival;
    @Valid
    private List<ProductImageRequest> images;

    @Valid
    private List<ProductVariantRequest> variants;
}
