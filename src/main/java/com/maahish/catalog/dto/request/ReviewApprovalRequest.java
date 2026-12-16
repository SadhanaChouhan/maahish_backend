package com.maahish.catalog.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ReviewApprovalRequest {

    @NotNull(message = "Approval decision is required")
    private Boolean approved;
}
