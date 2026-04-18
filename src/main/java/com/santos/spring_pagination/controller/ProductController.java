package com.santos.spring_pagination.controller;

import com.santos.spring_pagination.dto.CursorPageResponse;
import com.santos.spring_pagination.dto.PageResponse;
import com.santos.spring_pagination.dto.ProductResponse;
import com.santos.spring_pagination.dto.SliceResponse;
import com.santos.spring_pagination.dto.WindowResponse;
import com.santos.spring_pagination.service.ProductService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
@Validated
public class ProductController {

    private final ProductService productService;

    // Offset + COUNT (Page<T>)
    @GetMapping
    public PageResponse<ProductResponse> listPage(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String name,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return productService.listPage(category, name, pageable);
    }

    // Slice<T> — sem COUNT
    @GetMapping("/slice")
    public SliceResponse<ProductResponse> listSlice(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String name,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return productService.listSlice(category, name, pageable);
    }

    // Keyset / cursor-based
    @GetMapping("/keyset")
    public CursorPageResponse<ProductResponse> listKeyset(
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int size
    ) {
        return productService.listKeyset(cursor, size);
    }

    // Window<T> + ScrollPosition
    @GetMapping("/window")
    public WindowResponse<ProductResponse> listWindow(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") @Min(1) @Max(100) int size
    ) {
        return productService.listWindow(category, cursor, size);
    }

    // @Query com countQuery explícito
    @GetMapping("/price-range")
    public PageResponse<ProductResponse> listByPriceRange(
            @RequestParam BigDecimal min,
            @RequestParam BigDecimal max,
            @PageableDefault(size = 10, sort = "price", direction = Sort.Direction.ASC) Pageable pageable
    ) {
        return productService.listByPriceRange(min, max, pageable);
    }

    // Specifications (filtros dinâmicos)
    @GetMapping("/search")
    public PageResponse<ProductResponse> search(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String name,
            @RequestParam(required = false) BigDecimal minPrice,
            @RequestParam(required = false) BigDecimal maxPrice,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return productService.search(category, name, minPrice, maxPrice, pageable);
    }
}
