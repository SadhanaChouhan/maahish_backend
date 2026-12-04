package com.maahish.catalog.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class VariantActiveRequest {

    @NotNull(message = "Active status is required")
    private Boolean active;
}
