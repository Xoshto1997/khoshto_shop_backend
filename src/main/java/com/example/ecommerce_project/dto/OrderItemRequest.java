package com.example.ecommerce_project.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;


@Data
public class OrderItemRequest {

    private Long productId;

    @NotBlank(message = "პროდუქტის დასახელება სავალდებულოა")
    private String productName;

    @NotNull(message = "რაოდენობის მითითება სავალდებულოა")
    @Min(value = 1, message = "რაოდენობა უნდა იყოს მინიმუმ 1")
    private Integer quantity;

    @NotNull(message = "ფასი სავალდებულოა")
    @Positive(message = "ფასი უნდა იყოს დადებითი რიცხვი")
    private BigDecimal price;

    private String selectedColorName;
    private String selectedColorHexCode;
    private String selectedColorImageUrl;

    private String colorName;
    private String hexCode;
}
