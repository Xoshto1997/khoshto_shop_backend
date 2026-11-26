package com.example.ecommerce_project.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ColorVariantRequest(
        @NotBlank(message = "ფერის სახელი სავალდებულოა")
        @Size(max = 80)
        String colorName,

        @NotBlank(message = "HEX კოდი სავალდებულოა")
        @Pattern(regexp = "^#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{3})$", message = "არასწორი HEX ფორმატი")
        String hexCode,

        String imageUrl
) {}