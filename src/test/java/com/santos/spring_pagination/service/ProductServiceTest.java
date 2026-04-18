package com.santos.spring_pagination.service;

import com.santos.spring_pagination.dto.PageResponse;
import com.santos.spring_pagination.dto.ProductResponse;
import com.santos.spring_pagination.dto.SliceResponse;
import com.santos.spring_pagination.dto.WindowResponse;
import com.santos.spring_pagination.entity.Product;
import com.santos.spring_pagination.mapper.ProductMapper;
import com.santos.spring_pagination.pagination.Cursor;
import com.santos.spring_pagination.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.SliceImpl;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Window;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductMapper productMapper;

    @InjectMocks
    private ProductService productService;

    @Test
    void listPageUsesCombinedCategoryAndNameFilterAndNormalizesCategory() {
        Product product = product(1L, "Book One", "books", "2026-04-17T12:00:00Z");
        ProductResponse response = response(1L, "Book One");
        Pageable pageable = PageRequest.of(0, 10, Sort.by("createdAt").descending());
        Page<Product> page = new PageImpl<>(List.of(product), pageable, 1);

        when(productRepository.findByCategoryIgnoreCaseAndNameContainingIgnoreCase("books", "one", pageable))
                .thenReturn(page);
        when(productMapper.toResponse(product)).thenReturn(response);

        PageResponse<ProductResponse> result = productService.listPage("Books", "one", pageable);

        assertThat(result.getContent()).containsExactly(response);
        assertThat(result.getTotalElements()).isEqualTo(1);
        verify(productRepository).findByCategoryIgnoreCaseAndNameContainingIgnoreCase("books", "one", pageable);
        verify(productRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void listSliceUsesCategoryFilterIgnoringCase() {
        Product product = product(1L, "Book One", "books", "2026-04-17T12:00:00Z");
        ProductResponse response = response(1L, "Book One");
        Pageable pageable = PageRequest.of(0, 10, Sort.by("createdAt").descending());
        SliceImpl<Product> slice = new SliceImpl<>(List.of(product), pageable, false);

        when(productRepository.findSliceByCategoryIgnoreCase("books", pageable)).thenReturn(slice);
        when(productMapper.toResponse(product)).thenReturn(response);

        SliceResponse<ProductResponse> result = productService.listSlice("Books", null, pageable);

        assertThat(result.getContent()).containsExactly(response);
        verify(productRepository).findSliceByCategoryIgnoreCase("books", pageable);
        verify(productRepository, never()).findSliceBy(any(Pageable.class));
    }

    @Test
    void listKeysetBuildsNextCursorWhenAnotherPageExists() {
        Product first = product(10L, "Newest", "books", "2026-04-17T12:00:00Z");
        Product second = product(9L, "Second", "books", "2026-04-17T11:00:00Z");
        Product third = product(8L, "Third", "books", "2026-04-17T10:00:00Z");
        ProductResponse firstResponse = response(10L, "Newest");
        ProductResponse secondResponse = response(9L, "Second");

        when(productRepository.findFirstPageKeyset(Limit.of(3))).thenReturn(List.of(first, second, third));
        when(productMapper.toResponseList(List.of(first, second))).thenReturn(List.of(firstResponse, secondResponse));

        var result = productService.listKeyset(null, 2);

        assertThat(result.getContent()).containsExactly(firstResponse, secondResponse);
        assertThat(result.isHasNext()).isTrue();
        assertThat(result.getNextCursor()).isEqualTo(new Cursor(second.getCreatedAt(), second.getId()).encode());
    }

    @Test
    void listKeysetUsesDecodedCursorForNextPage() {
        Product next = product(7L, "Next", "books", "2026-04-17T09:00:00Z");
        ProductResponse nextResponse = response(7L, "Next");
        Cursor cursor = new Cursor(Instant.parse("2026-04-17T10:00:00Z"), 8L);

        when(productRepository.findNextPageKeyset(cursor.createdAt(), cursor.id(), Limit.of(2))).thenReturn(List.of(next));
        when(productMapper.toResponseList(List.of(next))).thenReturn(List.of(nextResponse));

        var result = productService.listKeyset(cursor.encode(), 1);

        assertThat(result.getContent()).containsExactly(nextResponse);
        assertThat(result.isHasNext()).isFalse();
        assertThat(result.getNextCursor()).isNull();
        verify(productRepository).findNextPageKeyset(cursor.createdAt(), cursor.id(), Limit.of(2));
    }

    @Test
    void listWindowUsesCaseInsensitiveCategoryQueryAndGeneratesCursor() {
        Product first = product(5L, "First", "books", "2026-04-17T12:00:00Z");
        Product second = product(4L, "Second", "books", "2026-04-17T11:00:00Z");
        ProductResponse firstResponse = response(5L, "First");
        ProductResponse secondResponse = response(4L, "Second");

        @SuppressWarnings("unchecked")
        Window<Product> window = mock(Window.class);
        when(window.getContent()).thenReturn(List.of(first, second));
        when(window.hasNext()).thenReturn(true);
        when(window.isEmpty()).thenReturn(false);
        when(window.size()).thenReturn(2);

        when(productRepository.findByCategoryIgnoreCaseOrderByCreatedAtDescIdDesc(
                eq("books"),
                any(ScrollPosition.class),
                eq(Limit.of(2))
        )).thenReturn(window);
        when(productMapper.toResponseList(List.of(first, second))).thenReturn(List.of(firstResponse, secondResponse));

        WindowResponse<ProductResponse> result = productService.listWindow("Books", null, 2);

        assertThat(result.getContent()).containsExactly(firstResponse, secondResponse);
        assertThat(result.isHasNext()).isTrue();
        assertThat(result.getNextCursor()).isEqualTo(new Cursor(second.getCreatedAt(), second.getId()).encode());
    }

    @Test
    void listWindowUsesCursorToBuildForwardScrollPosition() {
        Product product = product(3L, "Tail", "books", "2026-04-17T09:00:00Z");
        ProductResponse response = response(3L, "Tail");
        Cursor cursor = new Cursor(Instant.parse("2026-04-17T10:00:00Z"), 4L);

        @SuppressWarnings("unchecked")
        Window<Product> window = mock(Window.class);
        when(window.getContent()).thenReturn(List.of(product));
        when(window.hasNext()).thenReturn(false);

        when(productRepository.findAllByOrderByCreatedAtDescIdDesc(any(ScrollPosition.class), eq(Limit.of(1))))
                .thenReturn(window);
        when(productMapper.toResponseList(List.of(product))).thenReturn(List.of(response));

        WindowResponse<ProductResponse> result = productService.listWindow(null, cursor.encode(), 1);

        assertThat(result.getContent()).containsExactly(response);
        assertThat(result.isHasNext()).isFalse();

        ArgumentCaptor<ScrollPosition> positionCaptor = ArgumentCaptor.forClass(ScrollPosition.class);
        verify(productRepository).findAllByOrderByCreatedAtDescIdDesc(positionCaptor.capture(), eq(Limit.of(1)));
        assertThat(positionCaptor.getValue()).isEqualTo(ScrollPosition.forward(
                java.util.Map.of("createdAt", cursor.createdAt(), "id", cursor.id())
        ));
    }

    @Test
    void listByPriceRangeRejectsInvertedBounds() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by("price"));

        assertThatThrownBy(() -> productService.listByPriceRange(new BigDecimal("100"), new BigDecimal("10"), pageable))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("min (100) must be less than or equal to max (10)");
    }

    @Test
    void searchRejectsInvertedBounds() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by("createdAt").descending());

        assertThatThrownBy(() -> productService.search(
                "Books",
                "book",
                new BigDecimal("100"),
                new BigDecimal("10"),
                pageable
        )).isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("minPrice (100) must be less than or equal to maxPrice (10)");
    }

    @Test
    void listPageRejectsUnknownSortProperty() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by("unknownField"));

        assertThatThrownBy(() -> productService.listPage(null, null, pageable))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unknown sort property: unknownField");
        verify(productRepository, never()).findAll(any(Pageable.class));
    }

    private static Product product(Long id, String name, String category, String createdAt) {
        return Product.builder()
                .id(id)
                .name(name)
                .category(category)
                .price(new BigDecimal("10.00"))
                .createdAt(Instant.parse(createdAt))
                .build();
    }

    private static ProductResponse response(Long id, String name) {
        return ProductResponse.builder()
                .id(id)
                .name(name)
                .category("books")
                .price(new BigDecimal("10.00"))
                .createdAt(Instant.parse("2026-04-17T12:00:00Z"))
                .build();
    }
}
