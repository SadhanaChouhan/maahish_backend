package com.maahish.shipping.dto.request;

import com.maahish.shipping.enums.ShippingRuleType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class ShippingRuleRequest {

    @NotBlank
    private String ruleName;

    @NotNull
    private ShippingRuleType ruleType;

    @NotNull
    @DecimalMin(value = "0", message = "Shipping charge cannot be negative")
    private BigDecimal shippingCharge;

    @DecimalMin(value = "0", message = "Minimum order amount cannot be negative")
    private BigDecimal minimumOrderAmount;

    private Boolean isFirstOrderOnly;

    private String state;

    private String city;

    private String pincode;

    @NotNull
    @Min(value = 0, message = "Priority cannot be negative")
    private Integer priority;

    private LocalDateTime startDate;

    private LocalDateTime endDate;

    @NotNull
    private Boolean active;
}
