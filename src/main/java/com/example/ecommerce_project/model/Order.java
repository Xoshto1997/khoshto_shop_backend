package com.example.ecommerce_project.model;

import com.example.ecommerce_project.constants.LabelPrintStatus;
import com.example.ecommerce_project.constants.OrderStatus;
import com.example.ecommerce_project.constants.PaymentMethod;
import com.example.ecommerce_project.constants.PaymentStatus;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String userEmail;

    private String companyName;
    private String taxId;
    private String companyAddress;

    private String customerName;
    private String phoneNumber;
    private String city;
    private String address;
    private String notes;

    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

    private LocalDateTime createdAt;

    @Builder.Default
    private Boolean labelPrinted = false;

    private LocalDateTime labelPrintedAt;

    private String labelPrintJobId;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    @JsonManagedReference
    private List<OrderItem> orderItems;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private LabelPrintStatus labelPrintStatus = LabelPrintStatus.NOT_PRINTED;

    private LocalDateTime labelPrintSentAt;

    @Builder.Default
    private Integer labelPrintAttempts = 0;

    @Column(length = 1000)
    private String labelPrintError;
}