package com.santos.spring_pagination.controller;

import com.santos.spring_pagination.dto.CursorPageResponse;
import com.santos.spring_pagination.dto.PageResponse;
import com.santos.spring_pagination.dto.ProductResponse;
import com.santos.spring_pagination.dto.SliceResponse;
import com.santos.spring_pagination.dto.WindowResponse;
import com.santos.spring_pagination.pagination.InvalidCursorException;
import com.santos.spring_pagination.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductController.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ProductService productService;

    private ProductResponse sample() {
        return ProductResponse.builder()
                .id(1L)
                .name("Book One")
                .category("Books")
                .price(new BigDecimal("10.00"))
                .createdAt(Instant.parse("2026-04-17T12:00:00Z"))
                .build();
    }

    // ---- /api/products ---------------------------------------------------

    @Test
    void listPageReturnsPageResponse() throws Exception {
        PageResponse<ProductResponse> body = PageResponse.<ProductResponse>builder()
                .content(List.of(sample()))
                .page(0).size(10).totalElements(1).totalPages(1)
                .first(true).last(true)
                .build();
        when(productService.listPage(eq("Books"), eq("one"), any(Pageable.class))).thenReturn(body);

        mvc.perform(get("/api/products").param("category", "Books").param("name", "one"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Book One"));

        verify(productService).listPage(eq("Books"), eq("one"), any(Pageable.class));
    }

    // ---- /api/products/slice --------------------------------------------

    @Test
    void listSliceOmitsTotals() throws Exception {
        SliceResponse<ProductResponse> body = SliceResponse.<ProductResponse>builder()
                .content(List.of(sample()))
                .page(0).size(10).first(true).last(false).hasNext(true)
                .build();
        when(productService.listSlice(eq(null), eq("book"), any(Pageable.class))).thenReturn(body);

        mvc.perform(get("/api/products/slice").param("name", "book"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasNext").value(true))
                .andExpect(jsonPath("$.totalElements").doesNotExist());
    }

    // ---- /api/products/keyset -------------------------------------------

    @Test
    void listKeysetReturnsCursorResponse() throws Exception {
        CursorPageResponse<ProductResponse> body = CursorPageResponse.<ProductResponse>builder()
                .content(List.of(sample()))
                .size(5).hasNext(true).nextCursor("abc")
                .build();
        when(productService.listKeyset(null, 5)).thenReturn(body);

        mvc.perform(get("/api/products/keyset").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextCursor").value("abc"));
    }

    @Test
    void listKeysetRejectsSizeBelowMin() throws Exception {
        mvc.perform(get("/api/products/keyset").param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listKeysetRejectsSizeAboveMax() throws Exception {
        mvc.perform(get("/api/products/keyset").param("size", "101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listKeysetInvalidCursorReturns400() throws Exception {
        when(productService.listKeyset(eq("bad"), any(Integer.class)))
                .thenThrow(new InvalidCursorException("bad", new RuntimeException("boom")));

        mvc.perform(get("/api/products/keyset").param("cursor", "bad"))
                .andExpect(status().isBadRequest());
    }

    // ---- /api/products/window -------------------------------------------

    @Test
    void listWindowAcceptsOptionalCategory() throws Exception {
        WindowResponse<ProductResponse> body = WindowResponse.<ProductResponse>builder()
                .content(List.of(sample())).size(10).hasNext(false)
                .build();
        when(productService.listWindow(null, null, 10)).thenReturn(body);

        mvc.perform(get("/api/products/window"))
                .andExpect(status().isOk());
    }

    @Test
    void listWindowRejectsInvalidSize() throws Exception {
        mvc.perform(get("/api/products/window").param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    // ---- /api/products/price-range --------------------------------------

    @Test
    void listByPriceRangeRequiresMinAndMax() throws Exception {
        mvc.perform(get("/api/products/price-range"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listByPriceRangeCallsService() throws Exception {
        PageResponse<ProductResponse> body = PageResponse.<ProductResponse>builder()
                .content(List.of(sample())).page(0).size(10)
                .totalElements(1).totalPages(1).first(true).last(true)
                .build();
        when(productService.listByPriceRange(
                eq(new BigDecimal("10")),
                eq(new BigDecimal("100")),
                any(Pageable.class))
        ).thenReturn(body);

        mvc.perform(get("/api/products/price-range").param("min", "10").param("max", "100"))
                .andExpect(status().isOk());
    }

    // ---- /api/products/search -------------------------------------------

    @Test
    void searchCallsServiceWithAllFilters() throws Exception {
        PageResponse<ProductResponse> body = PageResponse.<ProductResponse>builder()
                .content(List.of()).page(0).size(10)
                .totalElements(0).totalPages(0).first(true).last(true)
                .build();
        when(productService.search(
                eq("Books"),
                eq("one"),
                eq(new BigDecimal("5")),
                eq(new BigDecimal("50")),
                any(Pageable.class))
        ).thenReturn(body);

        mvc.perform(get("/api/products/search")
                        .param("category", "Books")
                        .param("name", "one")
                        .param("minPrice", "5")
                        .param("maxPrice", "50"))
                .andExpect(status().isOk());

        verify(productService).search(
                eq("Books"), eq("one"),
                eq(new BigDecimal("5")), eq(new BigDecimal("50")),
                any(Pageable.class));
    }
}
