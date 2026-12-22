package com.example.ecommerce_project.dto;

import lombok.Data;

@Data
public class AddToCartRequest {
    private Long productId;
    private Integer quantity;
    private String colorName;
    private String hexCode;
}