package com.example.ecommerce_project.controller;

import com.example.ecommerce_project.constants.ProductType;
import com.example.ecommerce_project.dto.ProductResponse;
import com.example.ecommerce_project.dto.ProductUpsertRequest;
import com.example.ecommerce_project.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @GetMapping
    public ResponseEntity<Page<ProductResponse>> getProducts(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) ProductType productType,
            @RequestParam(required = false) String color,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ResponseEntity.ok(
                productService.searchProducts(q, category, productType, color, includeInactive, page, size)
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<ProductResponse> getProductById(@PathVariable Long id) {
        return ResponseEntity.ok(productService.getProductById(id));
    }

    @PostMapping(value = "/add", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductResponse> addProduct(
            @Valid @RequestPart("product") ProductUpsertRequest request,
            @RequestPart(value = "coverImage", required = false) MultipartFile coverFile,
            @RequestPart(value = "carouselImages", required = false) List<MultipartFile> carouselFiles,
            @RequestPart(value = "colorVariantFiles", required = false) List<MultipartFile> colorVariantFiles
    ) throws IOException {
        return ResponseEntity.ok(
                productService.createProduct(request, coverFile, carouselFiles, colorVariantFiles)
        );
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ProductResponse> updateProduct(
            @PathVariable Long id,
            @Valid @RequestPart("product") ProductUpsertRequest request,
            @RequestPart(value = "coverImage", required = false) MultipartFile coverFile,
            @RequestPart(value = "carouselImages", required = false) List<MultipartFile> carouselFiles,
            @RequestPart(value = "colorVariantFiles", required = false) List<MultipartFile> colorVariantFiles
    ) throws IOException {
        return ResponseEntity.ok(
                productService.updateProduct(id, request, coverFile, carouselFiles, colorVariantFiles)
        );
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteProduct(@PathVariable Long id) {
        productService.delete(id);
        return ResponseEntity.noContent().build();
    }
}