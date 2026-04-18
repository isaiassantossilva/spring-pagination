package com.santos.spring_pagination.service;

import com.santos.spring_pagination.dto.CursorPageResponse;
import com.santos.spring_pagination.dto.PageResponse;
import com.santos.spring_pagination.dto.ProductResponse;
import com.santos.spring_pagination.dto.SliceResponse;
import com.santos.spring_pagination.dto.WindowResponse;
import com.santos.spring_pagination.entity.Product;
import com.santos.spring_pagination.mapper.ProductMapper;
import com.santos.spring_pagination.pagination.Cursor;
import com.santos.spring_pagination.pagination.SortWhitelist;
import com.santos.spring_pagination.repository.ProductRepository;
import com.santos.spring_pagination.repository.ProductSpecifications;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProductService {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;

    // ---- Page<T> ----------------------------------------------------------

    public PageResponse<ProductResponse> listPage(String category, String name, Pageable pageable) {
        Pageable safe = SortWhitelist.validate(pageable, SortWhitelist.PRODUCT_FIELDS);
        String normalizedCategory = normalize(category);
        boolean hasCategory = normalizedCategory != null;
        boolean hasName = hasText(name);

        Page<Product> page;
        if (hasCategory && hasName) {
            page = productRepository.findByCategoryIgnoreCaseAndNameContainingIgnoreCase(
                    normalizedCategory,
                    name,
                    safe
            );
        } else if (hasCategory) {
            page = productRepository.findByCategoryIgnoreCase(normalizedCategory, safe);
        } else if (hasName) {
            page = productRepository.findByNameContainingIgnoreCase(name, safe);
        } else {
            page = productRepository.findAll(safe);
        }
        return PageResponse.from(page, productMapper::toResponse);
    }

    // ---- Slice<T> ---------------------------------------------------------

    public SliceResponse<ProductResponse> listSlice(String category, String name, Pageable pageable) {
        Pageable safe = SortWhitelist.validate(pageable, SortWhitelist.PRODUCT_FIELDS);
        String normalizedCategory = normalize(category);
        boolean hasCategory = normalizedCategory != null;
        boolean hasName = hasText(name);

        Slice<Product> slice;
        if (hasCategory && hasName) {
            slice = productRepository.findSliceByCategoryIgnoreCaseAndNameContainingIgnoreCase(
                    normalizedCategory,
                    name,
                    safe
            );
        } else if (hasCategory) {
            slice = productRepository.findSliceByCategoryIgnoreCase(normalizedCategory, safe);
        } else if (hasName) {
            slice = productRepository.findSliceByNameContainingIgnoreCase(name, safe);
        } else {
            slice = productRepository.findSliceBy(safe);
        }
        return SliceResponse.from(slice, productMapper::toResponse);
    }

    // ---- Keyset manual ----------------------------------------------------

    public CursorPageResponse<ProductResponse> listKeyset(String cursor, int size) {
        Optional<Cursor> decoded = Cursor.decode(cursor);
        Limit limit = Limit.of(size + 1);
        List<Product> rows = decoded
                .map(c -> productRepository.findNextPageKeyset(c.createdAt(), c.id(), limit))
                .orElseGet(() -> productRepository.findFirstPageKeyset(limit));

        boolean hasNext = rows.size() > size;
        List<Product> pageRows = hasNext ? rows.subList(0, size) : rows;

        String nextCursor = null;
        if (hasNext) {
            Product last = pageRows.get(pageRows.size() - 1);
            nextCursor = new Cursor(last.getCreatedAt(), last.getId()).encode();
        }

        return CursorPageResponse.<ProductResponse>builder()
                .content(productMapper.toResponseList(pageRows))
                .size(size)
                .hasNext(hasNext)
                .nextCursor(nextCursor)
                .build();
    }

    // ---- Window<T> + ScrollPosition --------------------------------------

    public WindowResponse<ProductResponse> listWindow(String category, String cursor, int size) {
        ScrollPosition position = Cursor.decode(cursor)
                .<ScrollPosition>map(c -> ScrollPosition.forward(Map.of(
                        "createdAt", c.createdAt(),
                        "id", c.id()
                )))
                .orElseGet(ScrollPosition::keyset);
        Limit limit = Limit.of(size);
        String normalizedCategory = normalize(category);

        Window<Product> window = normalizedCategory != null
                ? productRepository.findByCategoryIgnoreCaseOrderByCreatedAtDescIdDesc(
                        normalizedCategory,
                        position,
                        limit
                )
                : productRepository.findAllByOrderByCreatedAtDescIdDesc(position, limit);

        boolean hasNext = window.hasNext();
        String nextCursor = null;
        if (hasNext && !window.isEmpty()) {
            Product last = window.getContent().get(window.size() - 1);
            nextCursor = new Cursor(last.getCreatedAt(), last.getId()).encode();
        }

        return WindowResponse.<ProductResponse>builder()
                .content(productMapper.toResponseList(window.getContent()))
                .size(size)
                .hasNext(hasNext)
                .nextCursor(nextCursor)
                .build();
    }

    // ---- @Query com countQuery -------------------------------------------

    public PageResponse<ProductResponse> listByPriceRange(BigDecimal min, BigDecimal max, Pageable pageable) {
        if (min.compareTo(max) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "min (%s) must be less than or equal to max (%s)".formatted(min, max)
            );
        }
        Pageable safe = SortWhitelist.validate(pageable, SortWhitelist.PRODUCT_FIELDS);
        Page<Product> page = productRepository.findByPriceRange(min, max, safe);
        return PageResponse.from(page, productMapper::toResponse);
    }

    // ---- Specifications --------------------------------------------------

    public PageResponse<ProductResponse> search(
            String category,
            String name,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Pageable pageable
    ) {
        if (minPrice != null && maxPrice != null && minPrice.compareTo(maxPrice) > 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "minPrice (%s) must be less than or equal to maxPrice (%s)".formatted(minPrice, maxPrice)
            );
        }
        Pageable safe = SortWhitelist.validate(pageable, SortWhitelist.PRODUCT_FIELDS);
        Specification<Product> spec = Specification.allOf(
                ProductSpecifications.hasCategory(category),
                ProductSpecifications.nameContains(name),
                ProductSpecifications.priceGreaterThanOrEqual(minPrice),
                ProductSpecifications.priceLessThanOrEqual(maxPrice)
        );
        Page<Product> page = productRepository.findAll(spec, safe);
        return PageResponse.from(page, productMapper::toResponse);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String normalize(String category) {
        return hasText(category) ? category.toLowerCase(Locale.ROOT) : null;
    }
}
