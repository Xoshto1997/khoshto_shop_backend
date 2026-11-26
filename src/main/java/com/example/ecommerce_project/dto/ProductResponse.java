package com.example.ecommerce_project.dto;

import com.example.ecommerce_project.constants.ProductType;

import java.util.List;
import java.util.Set;


public record ProductResponse(
        Long id,
        String productName,
        Double price,
        String description,
        String category,
        String coverImage,
        boolean active,
        List<String> carouselImages,
        Set<ProductType> productTypes,
        List<ColorVariantResponse> colorVariants
) {}