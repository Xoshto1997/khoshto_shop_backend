package com.example.ecommerce_project.controller;

import com.example.ecommerce_project.dto.AddToCartRequest;
import com.example.ecommerce_project.model.Cart;
import com.example.ecommerce_project.service.CartService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/cart")
@RequiredArgsConstructor
public class CartController {

    private final CartService cartService;

    @GetMapping
    public ResponseEntity<Cart> getCart() {
        return ResponseEntity.ok(cartService.getOrCreateCart());
    }

    @PostMapping("/items")
    public ResponseEntity<Cart> addProductToCart(@RequestBody AddToCartRequest request) {
        return ResponseEntity.ok(cartService.addProductToCart(
                request.getProductId(),
                request.getQuantity(),
                request.getColorName(),
                request.getHexCode()
        ));
    }

    @PutMapping("/update")
    public ResponseEntity<Cart> updateProductQuantity(
            @RequestParam Long productId,
            @RequestParam Integer quantity,
            @RequestParam(required = false) String colorName,
            @RequestParam(required = false) String hexCode
    ) {
        return ResponseEntity.ok(cartService.updateProductQuantity(productId, quantity, colorName, hexCode));
    }

    @DeleteMapping("/remove/{productId}")
    public ResponseEntity<Cart> removeProductFromCart(
            @PathVariable Long productId,
            @RequestParam(required = false) String colorName,
            @RequestParam(required = false) String hexCode
    ) {
        return ResponseEntity.ok(cartService.removeProductFromCart(productId, colorName, hexCode));
    }
}