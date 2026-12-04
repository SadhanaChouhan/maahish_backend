package com.maahish.cart.service;

import com.maahish.common.exception.BadRequestException;
import com.maahish.cart.entity.Cart;
import com.maahish.cart.entity.CartItem;
import com.maahish.cart.repository.CartItemRepository;
import com.maahish.cart.dto.request.CartItemRequest;
import com.maahish.cart.dto.response.CartItemResponse;
import com.maahish.cart.repository.CartRepository;
import com.maahish.cart.dto.response.CartResponse;
import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.ProductVariant;
import com.maahish.catalog.mapper.ProductMapper;
import com.maahish.catalog.service.ProductStockService;
import com.maahish.catalog.util.VariantPricing;
import com.maahish.catalog.repository.ProductRepository;
import com.maahish.catalog.enums.ProductStatus;
import com.maahish.common.exception.ResourceNotFoundException;
import com.maahish.common.security.ShoppingAccessValidator;
import com.maahish.user.entity.User;
import com.maahish.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CartServiceImpl implements CartService {

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final ProductMapper productMapper;
    private final ShoppingAccessValidator shoppingAccessValidator;

    @Override
    @Transactional(readOnly = true)
    public CartResponse getCart(Long userId) {
        shoppingAccessValidator.requireCustomer(userId);
        Cart cart = getOrCreateCart(userId);
        return toCartResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse addItem(Long userId, CartItemRequest request) {
        shoppingAccessValidator.requireCustomer(userId);
        Cart cart = getOrCreateCart(userId);
        Product product = getActiveProduct(request.getProductId());
        ProductVariant variant = resolveVariant(product, request.getVariantId());
        validateLineStock(product, variant, request.getQuantity());

        CartItem item = findExistingItem(cart, product, variant);
        if (item != null) {
            return toCartResponse(cart);
        }
        item = CartItem.builder()
                .cart(cart)
                .product(product)
                .variant(variant)
                .quantity(request.getQuantity())
                .build();
        cart.getItems().add(item);
        cartRepository.save(cart);
        return toCartResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse updateItem(Long userId, Long itemId, CartItemRequest request) {
        shoppingAccessValidator.requireCustomer(userId);
        Cart cart = getOrCreateCart(userId);
        CartItem item = cartItemRepository.findById(itemId)
                .filter(ci -> ci.getCart().getId().equals(cart.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found"));
        Product product = getActiveProduct(request.getProductId());
        Long variantId = request.getVariantId() != null
                ? request.getVariantId()
                : (item.getVariant() != null ? item.getVariant().getId() : null);
        ProductVariant variant = resolveVariant(product, variantId);
        validateLineStock(product, variant, request.getQuantity());
        if (variant != null) {
            cartItemRepository.findByCartAndVariant(cart, variant)
                    .filter(existing -> !existing.getId().equals(item.getId()))
                    .ifPresent(existing -> {
                        throw new BadRequestException("This colour is already in your cart");
                    });
        }
        item.setProduct(product);
        item.setVariant(variant);
        item.setQuantity(request.getQuantity());
        cartRepository.save(cart);
        return toCartResponse(cart);
    }

    @Override
    @Transactional
    public CartResponse removeItem(Long userId, Long itemId) {
        shoppingAccessValidator.requireCustomer(userId);
        Cart cart = getOrCreateCart(userId);
        CartItem item = cartItemRepository.findById(itemId)
                .filter(ci -> ci.getCart().getId().equals(cart.getId()))
                .orElseThrow(() -> new ResourceNotFoundException("Cart item not found"));
        cart.getItems().remove(item);
        cartItemRepository.delete(item);
        return toCartResponse(cart);
    }

    @Override
    @Transactional
    public void clearCart(Long userId) {
        shoppingAccessValidator.requireCustomer(userId);
        Cart cart = getOrCreateCart(userId);
        cartItemRepository.deleteByCart(cart);
        cart.getItems().clear();
    }

    private Cart getOrCreateCart(Long userId) {
        return cartRepository.findByUserId(userId)
                .orElseGet(() -> {
                    User user = userRepository.findById(userId)
                            .orElseThrow(() -> new ResourceNotFoundException("User not found"));
                    Cart cart = Cart.builder().user(user).build();
                    return cartRepository.save(cart);
                });
    }

    private Product getActiveProduct(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (product.getStatus() != ProductStatus.ACTIVE) {
            throw new BadRequestException("Product is not available");
        }
        return product;
    }

    private ProductVariant resolveVariant(Product product, Long variantId) {
        if (product.getVariants() == null || product.getVariants().isEmpty()) {
            return null;
        }
        if (VariantPricing.activeVariants(product).isEmpty()) {
            throw new BadRequestException("This product is not available");
        }
        if (variantId == null) {
            ProductVariant fallback = VariantPricing.defaultSellable(product);
            if (fallback == null) {
                throw new BadRequestException("Please select a colour");
            }
            return fallback;
        }
        return VariantPricing.activeVariants(product).stream()
                .filter(variant -> variantId.equals(variant.getId()))
                .findFirst()
                .orElseThrow(() -> new BadRequestException("Selected colour is not available"));
    }

    private CartItem findExistingItem(Cart cart, Product product, ProductVariant variant) {
        if (variant != null) {
            return cartItemRepository.findByCartAndVariant(cart, variant).orElse(null);
        }
        return cartItemRepository.findByCartAndProduct(cart, product).orElse(null);
    }

    private void validateLineStock(Product product, ProductVariant variant, int quantity) {
        int available = variant != null
                ? VariantPricing.available(variant)
                : ProductStockService.availableStock(product);
        if (available < quantity) {
            throw new BadRequestException("Insufficient stock. Available: " + available);
        }
    }

    private CartResponse toCartResponse(Cart cart) {
        List<CartItemResponse> items = cart.getItems().stream()
                .map(this::toItemResponse)
                .toList();
        BigDecimal subtotal = items.stream()
                .map(CartItemResponse::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        int totalItems = items.stream().mapToInt(CartItemResponse::getQuantity).sum();

        return CartResponse.builder()
                .id(cart.getId())
                .items(items)
                .totalItems(totalItems)
                .subtotal(subtotal)
                .build();
    }

    private CartItemResponse toItemResponse(CartItem item) {
        Product product = item.getProduct();
        ProductVariant variant = item.getVariant();
        String imageUrl = variant != null && VariantPricing.primaryImageUrl(variant) != null
                ? VariantPricing.primaryImageUrl(variant)
                : productMapper.toSummary(product).getPrimaryImageUrl();
        BigDecimal unitPrice = variant != null
                ? VariantPricing.sellingPrice(product, variant)
                : product.getSellingPrice();
        int available = variant != null
                ? VariantPricing.available(variant)
                : ProductStockService.availableStock(product);
        return CartItemResponse.builder()
                .id(item.getId())
                .productId(product.getId())
                .variantId(variant != null ? variant.getId() : null)
                .colorName(variant != null ? variant.getColorName() : product.getColor())
                .productName(product.getName())
                .productSlug(product.getSlug())
                .imageUrl(imageUrl)
                .quantity(item.getQuantity())
                .unitPrice(unitPrice)
                .lineTotal(unitPrice.multiply(BigDecimal.valueOf(item.getQuantity())))
                .availableStock(available)
                .build();
    }
}
