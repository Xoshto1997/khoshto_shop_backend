package com.example.ecommerce_project.dto;

import com.example.ecommerce_project.constants.ProductType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Set;

public record ProductUpsertRequest(
        @NotBlank(message = "პროდუქტის სახელი სავალდებულოა")
        @Size(max = 150)
        String productName,

        @NotNull(message = "ფასი სავალდებულოა")
        @PositiveOrZero(message = "ფასი არ შეიძლება იყოს უარყოფითი")
        Double price,

        @Size(max = 2000)
        String description,

        @Size(max = 100)
        String category,

        Boolean active,

        Set<ProductType> productTypes,

        @Valid
        List<ColorVariantRequest> colorVariants
) {}