package com.maahish.shipping.controller;

import com.maahish.common.dto.response.ApiResponse;
import com.maahish.shipping.dto.response.PublicShippingInfoResponse;
import com.maahish.shipping.service.ShippingRuleService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/shipping")
@RequiredArgsConstructor
@Tag(name = "Shipping", description = "Customer-visible shipping charges and offers")
public class ShippingOfferController {

    private final ShippingRuleService shippingRuleService;

    @GetMapping("/offers")
    @Operation(summary = "Active shipping charge and offers for customers")
    public ResponseEntity<ApiResponse<PublicShippingInfoResponse>> offers() {
        return ResponseEntity.ok(ApiResponse.success(shippingRuleService.getPublicInfo()));
    }
}
