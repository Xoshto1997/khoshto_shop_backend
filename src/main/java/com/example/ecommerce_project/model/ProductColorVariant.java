package com.example.ecommerce_project.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Embeddable
@Data
@AllArgsConstructor
@NoArgsConstructor
public class ProductColorVariant {

    @Column(nullable = false, length = 80)
    private String colorName;

    @Column(nullable = false, length = 16)
    private String hexCode;

    @Column(length = 500)
    private String imageUrl;
}