package com.example.ecommerce_project.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.example.ecommerce_project.constants.ProductType;
import com.example.ecommerce_project.dto.ColorVariantRequest;
import com.example.ecommerce_project.dto.ColorVariantResponse;
import com.example.ecommerce_project.dto.ProductResponse;
import com.example.ecommerce_project.dto.ProductUpsertRequest;
import com.example.ecommerce_project.exception.ResourceNotFoundException;
import com.example.ecommerce_project.model.Product;
import com.example.ecommerce_project.model.ProductColorVariant;
import com.example.ecommerce_project.repository.ProductRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.*;

@RequiredArgsConstructor
@Service
public class ProductService {

    private static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024; // 10 MB

    private final ProductRepository productRepository;
    private final Cloudinary cloudinary;

    @Transactional
    public ProductResponse createProduct(
            ProductUpsertRequest request,
            MultipartFile coverFile,
            List<MultipartFile> carouselFiles,
            List<MultipartFile> colorVariantFiles
    ) throws IOException {
        Product product = new Product();
        product.setActive(request.active() != null ? request.active() : true);
        applyCommonFieldsAndMedia(product, request, coverFile, carouselFiles, colorVariantFiles);
        return toResponse(productRepository.save(product));
    }

    @Transactional
    public ProductResponse updateProduct(
            Long id,
            ProductUpsertRequest request,
            MultipartFile coverFile,
            List<MultipartFile> carouselFiles,
            List<MultipartFile> colorVariantFiles
    ) throws IOException {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("პროდუქტი ვერ მოიძებნა ID-ით: " + id));

        if (request.active() != null) {
            product.setActive(request.active());
        }
        applyCommonFieldsAndMedia(product, request, coverFile, carouselFiles, colorVariantFiles);
        return toResponse(productRepository.save(product));
    }

    public Page<ProductResponse> searchProducts(
            String q,
            String category,
            ProductType productType,
            String color,
            boolean includeInactive,
            int page,
            int size
    ) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by("id").descending());

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAdmin = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
        boolean effectiveIncludeInactive = includeInactive && isAdmin;

        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            query.distinct(true);

            if (!effectiveIncludeInactive) {
                predicates.add(cb.isTrue(root.get("active")));
            }

            if (StringUtils.hasText(q)) {
                String pattern = "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
                Predicate byName = cb.like(cb.lower(root.get("productName")), pattern);
                Predicate byDesc = cb.like(cb.lower(cb.coalesce(root.get("description"), "")), pattern);
                Predicate byCat = cb.like(cb.lower(cb.coalesce(root.get("category"), "")), pattern);
                predicates.add(cb.or(byName, byDesc, byCat));
            }

            if (StringUtils.hasText(category)) {
                predicates.add(cb.equal(
                        cb.lower(root.get("category")),
                        category.trim().toLowerCase(Locale.ROOT)
                ));
            }

            if (productType != null) {
                Join<Product, ProductType> typeJoin = root.join("productTypes", JoinType.INNER);
                predicates.add(cb.equal(typeJoin, productType));
            }

            if (StringUtils.hasText(color)) {
                Join<Product, ProductColorVariant> colorJoin = root.join("colorVariants", JoinType.INNER);
                predicates.add(cb.equal(
                        cb.lower(colorJoin.get("colorName")),
                        color.trim().toLowerCase(Locale.ROOT)
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        return productRepository.findAll(spec, pageable).map(this::toResponse);
    }

    public ProductResponse getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("პროდუქტი ID-ით: " + id + " ვერ მოიძებნა!"));
        return toResponse(product);
    }

    @Transactional
    public void delete(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("პროდუქტი ვერ მოიძებნა ID-ით: " + id));
        product.setActive(false);
        productRepository.save(product);
    }

    private void applyCommonFieldsAndMedia(
            Product product,
            ProductUpsertRequest request,
            MultipartFile coverFile,
            List<MultipartFile> carouselFiles,
            List<MultipartFile> colorVariantFiles
    ) throws IOException {
        if (request.price() != null && request.price() < 0) {
            throw new IllegalArgumentException("ფასი არ შეიძლება იყოს უარყოფითი!");
        }

        product.setProductName(request.productName().trim());
        product.setPrice(request.price());
        product.setDescription(request.description());
        product.setCategory(StringUtils.hasText(request.category()) ? request.category().trim() : null);

        Set<ProductType> types = request.productTypes() != null
                ? new LinkedHashSet<>(request.productTypes())
                : new LinkedHashSet<>();
        product.setProductTypes(types);

        if (coverFile != null && !coverFile.isEmpty()) {
            product.setCoverImage(uploadValidatedImage(coverFile));
        }

        if (carouselFiles != null && !carouselFiles.isEmpty()) {
            List<String> uploadedCarousel = new ArrayList<>();
            for (MultipartFile file : carouselFiles) {
                if (file != null && !file.isEmpty()) {
                    String url = uploadValidatedImage(file);
                    if (url != null) {
                        uploadedCarousel.add(url);
                    }
                }
            }
            if (!uploadedCarousel.isEmpty()) {
                product.setCarouselImages(uploadedCarousel);
            }
        }

        if (request.colorVariants() != null) {
            List<ProductColorVariant> variants = new ArrayList<>();
            List<ColorVariantRequest> reqVariants = request.colorVariants();

            for (int i = 0; i < reqVariants.size(); i++) {
                ColorVariantRequest dto = reqVariants.get(i);
                String imageUrl = StringUtils.hasText(dto.imageUrl()) ? dto.imageUrl().trim() : null;

                if (colorVariantFiles != null && i < colorVariantFiles.size()) {
                    MultipartFile variantFile = colorVariantFiles.get(i);
                    if (variantFile != null && !variantFile.isEmpty()) {
                        imageUrl = uploadValidatedImage(variantFile);
                    }
                }

                if (!StringUtils.hasText(imageUrl)) {
                    imageUrl = product.getCoverImage();
                }

                variants.add(new ProductColorVariant(
                        dto.colorName().trim(),
                        dto.hexCode().trim(),
                        imageUrl
                ));
            }
            product.setColorVariants(variants);
        }
    }

    private String uploadValidatedImage(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            return null;
        }
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("ფაილის ზომა არ უნდა აღემატებოდეს 10 MB-ს");
        }

        String contentType = file.getContentType();
        if (contentType == null || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new IllegalArgumentException("დაშვებულია მხოლოდ სურათის ფორმატები");
        }

        byte[] bytes = file.getBytes();
        if (!hasValidImageSignature(bytes)) {
            throw new IllegalArgumentException("ფაილის შიგთავსი არ წარმოადგენს ვალიდურ სურათს");
        }

        Map<?, ?> uploadResult = cloudinary.uploader().upload(
                bytes,
                ObjectUtils.asMap("resource_type", "image")
        );

        Object secureUrl = uploadResult.get("secure_url");
        return secureUrl != null ? secureUrl.toString() : Objects.toString(uploadResult.get("url"), null);
    }

    private boolean hasValidImageSignature(byte[] data) {
        if (data == null || data.length < 4) {
            return false;
        }
        // JPEG: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return true;
        }
        // PNG: 89 50 4E 47
        if (data.length >= 8
                && (data[0] & 0xFF) == 0x89 && data[1] == 0x50 && data[2] == 0x4E && data[3] == 0x47) {
            return true;
        }
        // GIF87a / GIF89a
        if (data.length >= 6 && data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8') {
            return true;
        }
        // WEBP: RIFF....WEBP
        if (data.length >= 12
                && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return true;
        }
        return false;
    }

    private ProductResponse toResponse(Product p) {
        List<ColorVariantResponse> variantDtos = p.getColorVariants() == null
                ? List.of()
                : p.getColorVariants().stream()
                .map(v -> new ColorVariantResponse(v.getColorName(), v.getHexCode(), v.getImageUrl()))
                .toList();

        return new ProductResponse(
                p.getId(),
                p.getProductName(),
                p.getPrice(),
                p.getDescription(),
                p.getCategory(),
                p.getCoverImage(),
                p.isActive(),
                p.getCarouselImages() != null ? List.copyOf(p.getCarouselImages()) : List.of(),
                p.getProductTypes() != null ? Set.copyOf(p.getProductTypes()) : Set.of(),
                variantDtos
        );
    }
}