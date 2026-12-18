package com.maahish.shipping.service;

import com.maahish.common.exception.BadRequestException;
import com.maahish.common.exception.ResourceNotFoundException;
import com.maahish.common.dto.response.PageResponse;
import com.maahish.common.util.PageMapper;
import com.maahish.common.util.PaginationUtil;
import com.maahish.shipping.dto.request.ShippingRuleRequest;
import com.maahish.shipping.dto.response.PublicShippingInfoResponse;
import com.maahish.shipping.dto.response.PublicShippingOfferResponse;
import com.maahish.shipping.dto.response.ShippingRuleResponse;
import com.maahish.shipping.entity.ShippingRule;
import com.maahish.shipping.enums.ShippingRuleType;
import com.maahish.shipping.repository.ShippingRuleRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ShippingRuleService {

    private static final DateTimeFormatter OFFER_DATE = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final ShippingRuleRepository shippingRuleRepository;

    @Transactional(readOnly = true)
    public PageResponse<ShippingRuleResponse> listRules(String search, int page, int size) {
        Page<ShippingRule> rules = StringUtils.hasText(search)
                ? shippingRuleRepository.findByRuleNameContainingIgnoreCase(
                search.trim(), PaginationUtil.createPageable(page, size, "priority", "asc"))
                : shippingRuleRepository.findAllByOrderByPriorityAscIdAsc(
                PaginationUtil.createPageable(page, size, "priority", "asc"));
        return PageMapper.toPageResponse(rules, this::toResponse);
    }

    @Transactional(readOnly = true)
    public ShippingRuleResponse getRule(Long id) {
        return toResponse(getEntity(id));
    }

    @Transactional(readOnly = true)
    public PublicShippingInfoResponse getPublicInfo() {
        List<ShippingRule> rules = shippingRuleRepository.findApplicableRules(LocalDateTime.now());
        ShippingRule defaultRule = rules.stream()
                .filter(rule -> rule.getRuleType() == ShippingRuleType.DEFAULT_CHARGE)
                .findFirst()
                .orElse(null);
        BigDecimal defaultCharge = defaultRule != null && defaultRule.getShippingCharge() != null
                ? defaultRule.getShippingCharge()
                : null;

        List<PublicShippingOfferResponse> offers = new ArrayList<>();
        for (ShippingRule rule : rules) {
            if (rule.getRuleType() == ShippingRuleType.DEFAULT_CHARGE) {
                continue;
            }
            PublicShippingOfferResponse offer = toPublicOffer(rule);
            if (offer != null) {
                offers.add(offer);
            }
        }

        return PublicShippingInfoResponse.builder()
                .defaultShippingCharge(defaultCharge)
                .defaultShippingMessage(defaultShippingMessage(defaultRule, defaultCharge))
                .offers(offers)
                .build();
    }

    @Transactional(readOnly = true)
    public List<ShippingRuleResponse> getActiveRules() {
        return shippingRuleRepository.findApplicableRules(java.time.LocalDateTime.now())
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ShippingRuleResponse createRule(ShippingRuleRequest request) {
        validateRequest(request, null);
        ShippingRule rule = mapToEntity(new ShippingRule(), request);
        return toResponse(shippingRuleRepository.save(rule));
    }

    @Transactional
    public ShippingRuleResponse updateRule(Long id, ShippingRuleRequest request) {
        ShippingRule rule = getEntity(id);
        validateRequest(request, id);
        mapToEntity(rule, request);
        return toResponse(shippingRuleRepository.save(rule));
    }

    @Transactional
    public ShippingRuleResponse activateRule(Long id) {
        ShippingRule rule = getEntity(id);
        rule.setActive(true);
        return toResponse(shippingRuleRepository.save(rule));
    }

    @Transactional
    public ShippingRuleResponse deactivateRule(Long id) {
        ShippingRule rule = getEntity(id);
        if (rule.getRuleType() == ShippingRuleType.DEFAULT_CHARGE) {
            throw new BadRequestException("Default shipping charge rule cannot be deactivated");
        }
        rule.setActive(false);
        return toResponse(shippingRuleRepository.save(rule));
    }

    @Transactional
    public void deleteRule(Long id) {
        ShippingRule rule = getEntity(id);
        if (rule.getRuleType() == ShippingRuleType.DEFAULT_CHARGE) {
            throw new BadRequestException("Default shipping charge rule cannot be deleted");
        }
        shippingRuleRepository.delete(rule);
    }

    private void validateRequest(ShippingRuleRequest request, Long existingId) {
        if (request.getShippingCharge().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Shipping charge cannot be negative");
        }
        if (request.getMinimumOrderAmount() != null
                && request.getMinimumOrderAmount().compareTo(BigDecimal.ZERO) < 0) {
            throw new BadRequestException("Minimum order amount cannot be negative");
        }
        if (request.getPriority() != null && request.getPriority() < 0) {
            throw new BadRequestException("Priority cannot be negative");
        }
        if (request.getRuleType() == ShippingRuleType.MINIMUM_ORDER_FREE
                && (request.getMinimumOrderAmount() == null
                || request.getMinimumOrderAmount().compareTo(BigDecimal.ZERO) <= 0)) {
            throw new BadRequestException("Minimum order amount is required for minimum-order free shipping");
        }
        if (request.getRuleType() == ShippingRuleType.STATE_WISE && !StringUtils.hasText(request.getState())) {
            throw new BadRequestException("State is required for state-wise shipping rule");
        }
        if (request.getRuleType() == ShippingRuleType.CITY_WISE && !StringUtils.hasText(request.getCity())) {
            throw new BadRequestException("City is required for city-wise shipping rule");
        }
        if (request.getRuleType() == ShippingRuleType.PINCODE_WISE && !StringUtils.hasText(request.getPincode())) {
            throw new BadRequestException("Pincode is required for pincode-wise shipping rule");
        }
        if (request.getStartDate() != null && request.getEndDate() != null
                && request.getEndDate().isBefore(request.getStartDate())) {
            throw new BadRequestException("End date must be after start date");
        }
    }

    private ShippingRule mapToEntity(ShippingRule rule, ShippingRuleRequest request) {
        rule.setRuleName(request.getRuleName().trim());
        rule.setRuleType(request.getRuleType());
        rule.setShippingCharge(request.getShippingCharge());
        rule.setMinimumOrderAmount(request.getMinimumOrderAmount());
        rule.setIsFirstOrderOnly(Boolean.TRUE.equals(request.getIsFirstOrderOnly()));
        rule.setState(trimToNull(request.getState()));
        rule.setCity(trimToNull(request.getCity()));
        rule.setPincode(trimToNull(request.getPincode()));
        rule.setPriority(request.getPriority());
        rule.setStartDate(request.getStartDate());
        rule.setEndDate(request.getEndDate());
        rule.setActive(Boolean.TRUE.equals(request.getActive()));
        return rule;
    }

    private String defaultShippingMessage(ShippingRule defaultRule, BigDecimal defaultCharge) {
        if (defaultRule == null || defaultCharge == null) {
            return null;
        }
        if (defaultCharge.signum() == 0) {
            return "Standard shipping is free on every order.";
        }
        return "Standard shipping is " + formatAmount(defaultCharge) + " on every order, unless an offer below applies.";
    }

    private PublicShippingOfferResponse toPublicOffer(ShippingRule rule) {
        String message = offerMessage(rule);
        if (message == null) {
            return null;
        }
        return PublicShippingOfferResponse.builder()
                .ruleType(rule.getRuleType().name())
                .title(rule.getRuleName())
                .message(message)
                .minimumOrderAmount(rule.getMinimumOrderAmount())
                .shippingCharge(rule.getShippingCharge())
                .build();
    }

    private String offerMessage(ShippingRule rule) {
        return switch (rule.getRuleType()) {
            case FIRST_ORDER_FREE -> Boolean.TRUE.equals(rule.getIsFirstOrderOnly())
                    ? "Free shipping on your first order."
                    : null;
            case MINIMUM_ORDER_FREE -> rule.getMinimumOrderAmount() == null
                    ? null
                    : "Free shipping on orders of " + formatAmount(rule.getMinimumOrderAmount()) + " or more.";
            case PROMOTIONAL_FREE -> festiveMessage(rule);
            case STATE_WISE, CITY_WISE, PINCODE_WISE, EXPRESS_DELIVERY -> locationChargeMessage(rule);
            case DEFAULT_CHARGE -> null;
        };
    }

    private String festiveMessage(ShippingRule rule) {
        StringBuilder message = new StringBuilder("Festive free shipping");
        if (rule.getMinimumOrderAmount() != null) {
            message.append(" on orders of ").append(formatAmount(rule.getMinimumOrderAmount())).append(" or more");
        }
        String place = placeLabel(rule);
        if (place != null) {
            message.append(" for ").append(place);
        }
        message.append('.');
        String schedule = scheduleLabel(rule);
        if (schedule != null) {
            message.append(' ').append(schedule);
        }
        return message.toString();
    }

    private String locationChargeMessage(ShippingRule rule) {
        BigDecimal charge = rule.getShippingCharge() == null ? BigDecimal.ZERO : rule.getShippingCharge();
        String amount = charge.signum() == 0 ? "Free shipping" : "Shipping is " + formatAmount(charge);
        String place = placeLabel(rule);
        if (rule.getRuleType() == ShippingRuleType.EXPRESS_DELIVERY) {
            return place == null
                    ? amount + " for express delivery."
                    : amount + " for express delivery to " + place + ".";
        }
        if (place == null) {
            return null;
        }
        return amount + " for " + place + ".";
    }

    private String placeLabel(ShippingRule rule) {
        if (StringUtils.hasText(rule.getPincode())) {
            return "PIN " + rule.getPincode().trim();
        }
        if (StringUtils.hasText(rule.getCity())) {
            return rule.getCity().trim();
        }
        if (StringUtils.hasText(rule.getState())) {
            return rule.getState().trim();
        }
        return null;
    }

    private String scheduleLabel(ShippingRule rule) {
        if (rule.getStartDate() != null && rule.getEndDate() != null) {
            return "Valid " + OFFER_DATE.format(rule.getStartDate()) + " to " + OFFER_DATE.format(rule.getEndDate()) + ".";
        }
        if (rule.getEndDate() != null) {
            return "Valid until " + OFFER_DATE.format(rule.getEndDate()) + ".";
        }
        if (rule.getStartDate() != null) {
            return "Valid from " + OFFER_DATE.format(rule.getStartDate()) + ".";
        }
        return null;
    }

    private String formatAmount(BigDecimal amount) {
        BigDecimal scaled = amount.stripTrailingZeros();
        if (scaled.scale() < 0) {
            scaled = scaled.setScale(0);
        }
        return "₹" + scaled.toPlainString();
    }

    private ShippingRule getEntity(Long id) {
        return shippingRuleRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shipping rule not found"));
    }

    private String trimToNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        return value.trim();
    }

    private ShippingRuleResponse toResponse(ShippingRule rule) {
        return ShippingRuleResponse.builder()
                .id(rule.getId())
                .ruleName(rule.getRuleName())
                .ruleType(rule.getRuleType())
                .shippingCharge(rule.getShippingCharge())
                .minimumOrderAmount(rule.getMinimumOrderAmount())
                .isFirstOrderOnly(rule.getIsFirstOrderOnly())
                .state(rule.getState())
                .city(rule.getCity())
                .pincode(rule.getPincode())
                .priority(rule.getPriority())
                .startDate(rule.getStartDate())
                .endDate(rule.getEndDate())
                .active(rule.getActive())
                .createdAt(rule.getCreatedAt())
                .updatedAt(rule.getUpdatedAt())
                .build();
    }
}
