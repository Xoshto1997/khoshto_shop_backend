package com.example.ecommerce_project.service;

import com.example.ecommerce_project.constants.OrderStatus;
import com.example.ecommerce_project.constants.PaymentMethod;
import com.example.ecommerce_project.constants.PaymentStatus;
import com.example.ecommerce_project.dto.AdminOrderResponse;
import com.example.ecommerce_project.dto.CreateManualOrderRequest;
import com.example.ecommerce_project.dto.DirectOrderRequest;
import com.example.ecommerce_project.dto.OrderItemRequest;
import com.example.ecommerce_project.event.OrderCreatedEvent;
import com.example.ecommerce_project.exception.ResourceNotFoundException;
import com.example.ecommerce_project.exception.TooManyRequestsException;
import com.example.ecommerce_project.model.Order;
import com.example.ecommerce_project.model.OrderItem;
import com.example.ecommerce_project.model.Product;
import com.example.ecommerce_project.model.ProductColorVariant;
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
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final String GUEST_DEFAULT_EMAIL = "guest@3dstudio.ge";
    private static final long ORDER_COOLDOWN_SECONDS = 300L;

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
                    item.getPrice() != null ? item.getPrice() : BigDecimal.ZERO,
                    item.getSelectedColorName(),
                    item.getSelectedColorHexCode(),
                    item.getSelectedColorImageUrl()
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
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean isGuest = authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken;

        if (request.getPhoneNumber() == null || request.getPhoneNumber().isBlank()) {
            throw new IllegalArgumentException("ტელეფონის ნომერი სავალდებულოა!");
        }

        String normalizedPhone = request.getPhoneNumber().trim();
        enforceOrderCooldown(isGuest, authentication, normalizedPhone);

        if (isGuest && request.getPaymentMethod() != null
                && request.getPaymentMethod() != PaymentMethod.BANK_TRANSFER) {
            throw new IllegalArgumentException(
                    "არარეგისტრირებული მომხმარებლისთვის დაშვებულია მხოლოდ საბანკო გადარიცხვა (BANK_TRANSFER)!"
            );
        }

        PaymentMethod resolvedPaymentMethod = isGuest
                ? PaymentMethod.BANK_TRANSFER
                : (request.getPaymentMethod() != null ? request.getPaymentMethod() : PaymentMethod.BANK_TRANSFER);

        String resolvedEmail = (request.getUserEmail() != null && !request.getUserEmail().isBlank())
                ? request.getUserEmail().trim()
                : GUEST_DEFAULT_EMAIL;

        BigDecimal totalAmount = BigDecimal.ZERO;

        Order order = Order.builder()
                .userEmail(resolvedEmail)
                .customerName(request.getCustomerName() != null ? request.getCustomerName().trim() : null)
                .phoneNumber(normalizedPhone)
                .city(request.getCity() != null ? request.getCity().trim() : null)
                .address(request.getAddress() != null ? request.getAddress().trim() : null)
                .notes(request.getNotes())
                .companyName(request.getCompanyName())
                .taxId(request.getTaxId())
                .companyAddress(request.getCompanyAddress())
                .paymentMethod(resolvedPaymentMethod)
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
                                "პროდუქტი \"" + product.getProductName() + "\" ამჟამად არ არის ხელმისაწვდომი!"
                        );
                    }

                    if (product.getPrice() == null || product.getPrice() <= 0) {
                        throw new IllegalStateException("პროდუქტის ფასი არასწორია!");
                    }

                    unitPrice = BigDecimal.valueOf(product.getPrice());
                    orderItem.setProduct(product);
                    orderItem.setProductName(product.getProductName());
                    applySelectedColorVariant(
                            orderItem,
                            firstNotBlank(itemDto.getSelectedColorName(), itemDto.getColorName()),
                            firstNotBlank(itemDto.getSelectedColorHexCode(), itemDto.getHexCode()),
                            product
                    );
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

        // კურიერთან გადახდისას ლეიბლი იბეჭდება მაშინვე (TELEGRAM-ის დასტურის გარეშე).
        // BANK_TRANSFER-ისას იბეჭდება მხოლოდ PAID დადასტურების შემდეგ.
        if (isCourierPayment(savedOrder.getPaymentMethod())) {
            publishPrintEvent(savedOrder.getId());
        }

        eventPublisher.publishEvent(new OrderCreatedEvent(savedOrder.getId()));

        return savedOrder;
    }

    private void enforceOrderCooldown(boolean isGuest, Authentication authentication, String normalizedPhone) {
        if (authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()))) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        Order lastOrder = null;

        if (!isGuest && authentication != null && authentication.getName() != null
                && !authentication.getName().isBlank()) {
            String email = authentication.getName().trim();
            lastOrder = orderRepository
                    .findTopByUserEmailAndUserEmailNotOrderByCreatedAtDesc(email, GUEST_DEFAULT_EMAIL)
                    .orElse(null);
        } else if (normalizedPhone != null && !normalizedPhone.isBlank()) {
            lastOrder = orderRepository
                    .findTopByPhoneNumberOrderByCreatedAtDesc(normalizedPhone)
                    .orElse(null);
        }

        if (lastOrder != null && lastOrder.getCreatedAt() != null) {
            long elapsed = Duration.between(lastOrder.getCreatedAt(), now).getSeconds();
            if (elapsed < ORDER_COOLDOWN_SECONDS) {
                long remaining = ORDER_COOLDOWN_SECONDS - elapsed;
                throw new TooManyRequestsException(
                        "შემდეგი შეკვეთის გაგზავნა შესაძლებელია " + remaining + " წამში.",
                        remaining
                );
            }
        }
    }

    public List<AdminOrderResponse> getAllOrdersForAdmin() {
        return orderRepository.findAllWithItemsAndProducts().stream()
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
                .paymentMethod(PaymentMethod.BANK_TRANSFER)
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
                    applySelectedColorVariant(orderItem, null, null, product);
                } else {
                    if (itemDto.getProductName() == null || itemDto.getProductName().isBlank()
                            || itemDto.getPrice() == null || itemDto.getPrice().compareTo(BigDecimal.ZERO) <= 0) {
                        throw new IllegalArgumentException("არასწორი პროდუქტის მონაცემები!");
                    }

                    unitPrice = itemDto.getPrice();
                    orderItem.setProductName(itemDto.getProductName().trim());
                    applySelectedColorVariant(orderItem, null, null, null);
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

        if (isCourierPayment(savedOrder.getPaymentMethod())) {
            publishPrintEvent(savedOrder.getId());
        }

        eventPublisher.publishEvent(new OrderCreatedEvent(savedOrder.getId()));

        return savedOrder;
    }

    public List<Order> getOrdersByUserEmail(String email) {
        if (email == null || email.isBlank()) {
            return List.of();
        }

        return orderRepository.findByUserEmailOrderByCreatedAtDesc(email);
    }

    private boolean isCourierPayment(PaymentMethod paymentMethod) {
        return paymentMethod != null && paymentMethod != PaymentMethod.BANK_TRANSFER;
    }

    private void applySelectedColorVariant(
            OrderItem orderItem,
            String rawColorName,
            String rawHexCode,
            Product product
    ) {
        String selectedColorName = rawColorName != null && !rawColorName.isBlank()
                ? rawColorName.trim()
                : null;

        if (selectedColorName == null) {
            if (product != null && product.getColorVariants() != null && product.getColorVariants().size() == 1) {
                ProductColorVariant singleVariant = product.getColorVariants().get(0);
                orderItem.setSelectedColorName(singleVariant.getColorName());
                orderItem.setSelectedColorHexCode(singleVariant.getHexCode());
                orderItem.setSelectedColorImageUrl(singleVariant.getImageUrl());
                return;
            }
            orderItem.setSelectedColorName("სტანდარტული");
            return;
        }

        if (product != null && product.getColorVariants() != null && !product.getColorVariants().isEmpty()) {
            ProductColorVariant selectedVariant = product.getColorVariants().stream()
                    .filter(variant -> variant.getColorName() != null)
                    .filter(variant -> variant.getColorName().equalsIgnoreCase(selectedColorName))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "არჩეული ფერი \"" + selectedColorName + "\" პროდუქტისთვის \""
                                    + product.getProductName() + "\" ვერ მოიძებნა!"
                    ));

            String selectedHexCode = rawHexCode != null && !rawHexCode.isBlank()
                    ? rawHexCode.trim()
                    : null;

            if (selectedHexCode != null
                    && selectedVariant.getHexCode() != null
                    && !selectedVariant.getHexCode().equalsIgnoreCase(selectedHexCode)) {
                throw new IllegalArgumentException(
                        "არჩეული ფერის კოდი არ ემთხვევა პროდუქტისთვის რეგისტრირებულ ფერს!"
                );
            }

            orderItem.setSelectedColorName(selectedVariant.getColorName());
            orderItem.setSelectedColorHexCode(selectedVariant.getHexCode());
            orderItem.setSelectedColorImageUrl(selectedVariant.getImageUrl());
        } else {
            orderItem.setSelectedColorName(selectedColorName);
            orderItem.setSelectedColorHexCode(rawHexCode);
        }
    }

    private String firstNotBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary.trim();
        }

        if (fallback != null && !fallback.isBlank()) {
            return fallback.trim();
        }

        return null;
    }

    private void publishPrintEvent(Long orderId) {
        eventPublisher.publishEvent(new OrderReadyForPrintingEvent(orderId));
    }
}