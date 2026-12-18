package com.maahish.shipping.dto.response;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class PublicShippingInfoResponse {

    private BigDecimal defaultShippingCharge;
    private String defaultShippingMessage;
    private List<PublicShippingOfferResponse> offers;
}
