package com.maahish.cart.repository;

import com.maahish.cart.entity.Cart;
import com.maahish.cart.entity.CartItem;
import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.ProductVariant;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    Optional<CartItem> findByCartAndProduct(Cart cart, Product product);

    Optional<CartItem> findByCartAndVariant(Cart cart, ProductVariant variant);

    List<CartItem> findByVariantIsNull();

    void deleteByCart(Cart cart);
}
