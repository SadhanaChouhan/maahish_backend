package com.maahish.shipping.dto.response;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class PublicShippingOfferResponse {

    private String ruleType;
    private String title;
    private String message;
    private BigDecimal minimumOrderAmount;
    private BigDecimal shippingCharge;
}
