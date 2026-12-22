package com.example.ecommerce_project.service;

import com.example.ecommerce_project.exception.ResourceNotFoundException;
import com.example.ecommerce_project.model.*;
import com.example.ecommerce_project.repository.CartRepository;
import com.example.ecommerce_project.repository.ProductRepository;
import com.example.ecommerce_project.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final UserRepository userRepository;
    private final ProductRepository productRepository;

    private Optional<Authentication> getCurrentAuthentication() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null
                || !auth.isAuthenticated()
                || auth instanceof AnonymousAuthenticationToken
                || "anonymousUser".equalsIgnoreCase(auth.getName())) {
            return Optional.empty();
        }
        return Optional.of(auth);
    }

    public User getCurrentUser() {
        String email = getCurrentAuthentication()
                .map(Authentication::getName)
                .orElseThrow(() -> new UsernameNotFoundException("მომხმარებელი არ არის ავტორიზებული"));

        return userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("მომხმარებელი ვერ მოიძებნა მეილით: " + email));
    }

    @Transactional
    public Cart getOrCreateCart() {
        Optional<Authentication> authOpt = getCurrentAuthentication();

        if (authOpt.isEmpty()) {
            return Cart.builder()
                    .items(new ArrayList<>())
                    .build();
        }

        User currentUser = getCurrentUser();

        return cartRepository.findByUserId(currentUser.getId())
                .orElseGet(() -> {
                    Cart newCart = Cart.builder()
                            .user(currentUser)
                            .items(new ArrayList<>())
                            .build();
                    return cartRepository.save(newCart);
                });
    }

    @Transactional
    public Cart addProductToCart(Long productId, Integer quantity, String colorName, String hexCode) {
        if (quantity == null || quantity <= 0) {
            throw new IllegalArgumentException("რაოდენობა უნდა იყოს მინიმუმ 1!");
        }

        if (colorName == null || colorName.isBlank()) {
            throw new IllegalArgumentException("ფერი აუცილებელია!");
        }

        if (hexCode == null || hexCode.isBlank()) {
            throw new IllegalArgumentException("ფერის კოდი აუცილებელია!");
        }

        Cart cart = getOrCreateCart();
        if (cart.getItems() == null) {
            cart.setItems(new ArrayList<>());
        }

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("პროდუქტი ვერ მოიძებნა ID-ით: " + productId));

        if (!product.isActive()) {
            throw new IllegalStateException("პროდუქტი ამჟამად არ არის ხელმისაწვდომი!");
        }

        ProductColorVariant selectedColor = product.getColorVariants().stream()
                .filter(color -> color.getColorName() != null && color.getColorName().equalsIgnoreCase(colorName.trim()))
                .filter(color -> color.getHexCode() != null && color.getHexCode().equalsIgnoreCase(hexCode.trim()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("არჩეული ფერი ამ პროდუქტისთვის არ არსებობს!"));

        CartItem existingItem = cart.getItems().stream()
                .filter(item -> item.getProduct() != null && productId.equals(item.getProduct().getId()))
                .filter(item -> item.getSelectedColorName() != null
                        && item.getSelectedColorName().equalsIgnoreCase(selectedColor.getColorName()))
                .filter(item -> item.getSelectedColorHexCode() != null
                        && item.getSelectedColorHexCode().equalsIgnoreCase(selectedColor.getHexCode()))
                .findFirst()
                .orElse(null);

        if (existingItem != null) {
            existingItem.setQuantity(existingItem.getQuantity() + quantity);
        } else {
            CartItem newItem = CartItem.builder()
                    .cart(cart)
                    .product(product)
                    .quantity(quantity)
                    .selectedColorName(selectedColor.getColorName())
                    .selectedColorHexCode(selectedColor.getHexCode())
                    .selectedColorImageUrl(selectedColor.getImageUrl())
                    .build();

            cart.getItems().add(newItem);
        }

        return cart.getUser() != null ? cartRepository.save(cart) : cart;
    }

    @Transactional
    public Cart removeProductFromCart(Long productId) {
        Cart cart = getOrCreateCart();
        if (cart.getItems() == null) {
            cart.setItems(new ArrayList<>());
            return cart;
        }

        cart.getItems().removeIf(item -> item.getProduct() != null && productId.equals(item.getProduct().getId()));

        return cart.getUser() != null ? cartRepository.save(cart) : cart;
    }

    @Transactional
    public Cart updateProductQuantity(Long productId, Integer quantity) {
        Cart cart = getOrCreateCart();
        if (cart.getItems() == null) {
            cart.setItems(new ArrayList<>());
            return cart;
        }

        if (quantity == null || quantity <= 0) {
            return removeProductFromCart(productId);
        }

        cart.getItems().stream()
                .filter(item -> item.getProduct() != null && productId.equals(item.getProduct().getId()))
                .findFirst()
                .ifPresent(item -> item.setQuantity(quantity));

        return cart.getUser() != null ? cartRepository.save(cart) : cart;
    }
}