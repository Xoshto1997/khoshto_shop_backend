package com.example.ecommerce_project.service;

import com.example.ecommerce_project.constants.OrderStatus;
import com.example.ecommerce_project.constants.PaymentStatus;
import com.example.ecommerce_project.dto.AdminOrderResponse;
import com.example.ecommerce_project.dto.CreateManualOrderRequest;
import com.example.ecommerce_project.dto.DirectOrderRequest;
import com.example.ecommerce_project.dto.OrderItemRequest;
import com.example.ecommerce_project.exception.ResourceNotFoundException;
import com.example.ecommerce_project.model.Order;
import com.example.ecommerce_project.model.OrderItem;
import com.example.ecommerce_project.model.Product;
import com.example.ecommerce_project.repository.OrderRepository;
import com.example.ecommerce_project.repository.ProductRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final ApplicationEventPublisher eventPublisher;

    public Page<AdminOrderResponse> getAdminOrdersPaged(String search, OrderStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Order> orderPage = orderRepository.findAllAdminOrdersPaged(search, status, pageable);

        return orderPage.map(this::mapToAdminOrderResponse);
    }

    private AdminOrderResponse mapToAdminOrderResponse(Order order) {
        List<AdminOrderResponse.AdminOrderItemDto> itemsDto = order.getOrderItems().stream().map(item -> {
            String name = "3D პროდუქტი";

            if (item.getProductName() != null && !item.getProductName().isBlank()) {
                name = item.getProductName();
            } else if (item.getProduct() != null && item.getProduct().getProductName() != null) {
                name = item.getProduct().getProductName();
            }

            return new AdminOrderResponse.AdminOrderItemDto(
                    name,
                    item.getQuantity(),
                    item.getPrice() != null ? item.getPrice() : BigDecimal.ZERO
            );
        }).collect(Collectors.toList());

        return AdminOrderResponse.builder()
                .id(order.getId())
                .userEmail(order.getUserEmail())
                .customerName(order.getCustomerName())
                .phoneNumber(order.getPhoneNumber())
                .city(order.getCity())
                .address(order.getAddress())
                .notes(order.getNotes())
                .companyName(order.getCompanyName())
                .taxId(order.getTaxId())
                .companyAddress(order.getCompanyAddress())
                .totalAmount(order.getTotalAmount())
                .status(order.getStatus())
                .paymentMethod(order.getPaymentMethod())
                .paymentStatus(order.getPaymentStatus())
                .createdAt(order.getCreatedAt())
                .orderItems(itemsDto)
                .build();
    }

    @Transactional
    public Order createDirectOrder(DirectOrderRequest request) {
        BigDecimal totalAmount = BigDecimal.ZERO;

        Order order = Order.builder()
                .userEmail(request.getUserEmail())
                .customerName(request.getCustomerName())
                .phoneNumber(request.getPhoneNumber())
                .city(request.getCity())
                .address(request.getAddress())
                .notes(request.getNotes())
                .companyName(request.getCompanyName())
                .taxId(request.getTaxId())
                .companyAddress(request.getCompanyAddress())
                .paymentMethod(request.getPaymentMethod())
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .orderItems(new ArrayList<>())
                .build();

        if (request.getItems() != null) {
            for (DirectOrderRequest.OrderItemDTO itemDto : request.getItems()) {
                if (itemDto.getQuantity() == null || itemDto.getQuantity() <= 0) {
                    throw new IllegalArgumentException("რაოდენობა უნდა იყოს მინიმუმ 1!");
                }

                OrderItem orderItem = new OrderItem();
                orderItem.setOrder(order);
                orderItem.setQuantity(itemDto.getQuantity());

                BigDecimal unitPrice;

                if (itemDto.getProductId() != null) {
                    Product product = productRepository.findById(itemDto.getProductId())
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "პროდუქტი ID-ით: " + itemDto.getProductId() + " ვერ მოიძებნა!"));

                    if (!product.isActive()) {
                        throw new IllegalStateException(
                                "პროდუქტი \"" + product.getProductName() + "\" ამჟამად არ არის ხელმისაწვდომი!");
                    }

                    if (product.getPrice() == null || product.getPrice() <= 0) {
                        throw new IllegalStateException("პროდუქტის ფასი არასწორია!");
                    }

                    unitPrice = BigDecimal.valueOf(product.getPrice());
                    orderItem.setProduct(product);
                    orderItem.setProductName(product.getProductName());
                } else {
                    if (itemDto.getProductName() == null || itemDto.getProductName().isBlank()
                            || itemDto.getPrice() == null || itemDto.getPrice() <= 0) {
                        throw new IllegalArgumentException("არასწორი პროდუქტის მონაცემები!");
                    }

                    unitPrice = BigDecimal.valueOf(itemDto.getPrice());
                    orderItem.setProductName(itemDto.getProductName().trim());
                }

                BigDecimal itemTotal = unitPrice.multiply(BigDecimal.valueOf(itemDto.getQuantity()));
                totalAmount = totalAmount.add(itemTotal);

                orderItem.setPrice(unitPrice);
                order.getOrderItems().add(orderItem);
            }
        }

        if (totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("შეკვეთის ჯამური თანხა უნდა იყოს დადებითი!");
        }

        order.setTotalAmount(totalAmount);

        Order savedOrder = orderRepository.save(order);
        publishPrintEvent(savedOrder.getId());

        return savedOrder;
    }

    public List<AdminOrderResponse> getAllOrdersForAdmin() {
        return orderRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt")).stream()
                .map(this::mapToAdminOrderResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public Order updateOrderStatus(Long orderId, OrderStatus newStatus) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("შეკვეთა ვერ მოიძებნა!"));

        order.setStatus(newStatus);

        if (newStatus == OrderStatus.PAID) {
            order.setPaymentStatus(PaymentStatus.PAID);
        }

        Order savedOrder = orderRepository.save(order);

        if (newStatus == OrderStatus.PAID) {
            publishPrintEvent(savedOrder.getId());
        }

        return savedOrder;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Order createManualOrder(CreateManualOrderRequest request) {
        BigDecimal totalAmount = BigDecimal.ZERO;

        Order order = Order.builder()
                .userEmail(request.getUserEmail())
                .companyName(request.getCompanyName())
                .taxId(request.getTaxId())
                .companyAddress(request.getCompanyAddress())
                .status(OrderStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .createdAt(LocalDateTime.now())
                .orderItems(new ArrayList<>())
                .build();

        if (request.getItems() != null) {
            for (OrderItemRequest itemDto : request.getItems()) {
                if (itemDto.getQuantity() <= 0) {
                    throw new IllegalArgumentException("რაოდენობა უნდა იყოს მინიმუმ 1!");
                }

                OrderItem orderItem = new OrderItem();
                orderItem.setOrder(order);
                orderItem.setQuantity(itemDto.getQuantity());

                BigDecimal unitPrice;

                if (itemDto.getProductId() != null) {
                    Product product = productRepository.findById(itemDto.getProductId())
                            .orElseThrow(() -> new ResourceNotFoundException(
                                    "პროდუქტი ID-ით: " + itemDto.getProductId() + " ვერ მოიძებნა!"));

                    if (product.getPrice() == null || product.getPrice() <= 0) {
                        throw new IllegalStateException("პროდუქტის ფასი არასწორია!");
                    }

                    unitPrice = BigDecimal.valueOf(product.getPrice());
                    orderItem.setProduct(product);
                    orderItem.setProductName(product.getProductName());
                } else {
                    if (itemDto.getProductName() == null || itemDto.getProductName().isBlank()
                            || itemDto.getPrice() == null || itemDto.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
                        throw new IllegalArgumentException("არასწორი პროდუქტის მონაცემები!");
                    }

                    unitPrice = itemDto.getPrice();
                    orderItem.setProductName(itemDto.getProductName().trim());
                }

                BigDecimal itemTotal = unitPrice.multiply(BigDecimal.valueOf(itemDto.getQuantity()));
                totalAmount = totalAmount.add(itemTotal);

                orderItem.setPrice(unitPrice);
                order.getOrderItems().add(orderItem);
            }
        }

        if (totalAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("შეკვეთის ჯამური თანხა უნდა იყოს დადებითი!");
        }

        order.setTotalAmount(totalAmount);

        Order savedOrder = orderRepository.save(order);
        publishPrintEvent(savedOrder.getId());

        return savedOrder;
    }

    public List<Order> getOrdersByUserEmail(String email) {
        if (email == null || email.isBlank()) {
            return List.of();
        }

        return orderRepository.findByUserEmailOrderByCreatedAtDesc(email);
    }

    private void publishPrintEvent(Long orderId) {
        eventPublisher.publishEvent(new OrderReadyForPrintingEvent(orderId));
    }
}