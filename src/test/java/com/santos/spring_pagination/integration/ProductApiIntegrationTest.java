package com.santos.spring_pagination.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProductApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void resetDatabase() {
        jdbcTemplate.update("delete from products");
    }

    @Test
    void listPageFiltersLegacyCategoryCaseInsensitively() throws Exception {
        insertRaw("Legacy Book", "Books", "15.00", "2026-04-17T12:00:00Z");
        insertRaw("Laptop", "electronics", "1500.00", "2026-04-17T11:00:00Z");

        mvc.perform(get("/api/products").param("category", "books"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Legacy Book"))
                .andExpect(jsonPath("$.content[0].category").value("Books"));
    }

    @Test
    void listSliceFiltersLegacyCategoryCaseInsensitively() throws Exception {
        insertRaw("Legacy Book", "Books", "15.00", "2026-04-17T12:00:00Z");
        insertRaw("New Book", "books", "16.00", "2026-04-17T11:00:00Z");
        insertRaw("Laptop", "electronics", "1500.00", "2026-04-17T10:00:00Z");

        mvc.perform(get("/api/products/slice")
                        .param("category", "books")
                        .param("size", "1")
                        .param("sort", "createdAt,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Legacy Book"))
                .andExpect(jsonPath("$.hasNext").value(true));
    }

    @Test
    void listKeysetReturnsCursorAndNextPageWithoutDuplicates() throws Exception {
        insertRaw("Newest", "books", "10.00", "2026-04-17T12:00:00Z");
        insertRaw("Middle", "books", "11.00", "2026-04-17T11:00:00Z");
        insertRaw("Oldest", "books", "12.00", "2026-04-17T10:00:00Z");

        MvcResult firstResult = mvc.perform(get("/api/products/keyset").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("Newest"))
                .andExpect(jsonPath("$.content[1].name").value("Middle"))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andReturn();

        String cursor = body(firstResult).get("nextCursor").asText();

        MvcResult secondResult = mvc.perform(get("/api/products/keyset").param("size", "2").param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Oldest"))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andReturn();

        assertThat(body(secondResult).get("nextCursor").isNull()).isTrue();
    }

    @Test
    void listKeysetRejectsMalformedCursor() throws Exception {
        mvc.perform(get("/api/products/keyset").param("cursor", "not-valid-base64"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listWindowFiltersLegacyCategoryCaseInsensitivelyAndAdvances() throws Exception {
        insertRaw("First", "Books", "10.00", "2026-04-17T12:00:00Z");
        insertRaw("Second", "books", "11.00", "2026-04-17T11:00:00Z");
        insertRaw("Third", "BOOKS", "12.00", "2026-04-17T10:00:00Z");
        insertRaw("Other", "electronics", "13.00", "2026-04-17T09:00:00Z");

        MvcResult firstResult = mvc.perform(get("/api/products/window")
                        .param("category", "books")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].name").value("First"))
                .andExpect(jsonPath("$.content[1].name").value("Second"))
                .andExpect(jsonPath("$.hasNext").value(true))
                .andReturn();

        String cursor = body(firstResult).get("nextCursor").asText();

        mvc.perform(get("/api/products/window")
                        .param("category", "books")
                        .param("size", "2")
                        .param("cursor", cursor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Third"))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void listByPriceRangeReturnsMatchingWindow() throws Exception {
        insertRaw("Budget", "books", "10.00", "2026-04-17T12:00:00Z");
        insertRaw("Premium", "books", "100.00", "2026-04-17T11:00:00Z");
        insertRaw("Luxury", "books", "1000.00", "2026-04-17T10:00:00Z");

        mvc.perform(get("/api/products/price-range")
                        .param("min", "50")
                        .param("max", "150")
                        .param("sort", "price,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Premium"));
    }

    @Test
    void listByPriceRangeRejectsInvertedRange() throws Exception {
        mvc.perform(get("/api/products/price-range")
                        .param("min", "100")
                        .param("max", "10"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchCombinesFiltersAndEscapesWildcards() throws Exception {
        insertRaw("100% Book", "Books", "15.00", "2026-04-17T12:00:00Z");
        insertRaw("1000 Book", "Books", "60.00", "2026-04-17T11:00:00Z");
        insertRaw("100% Laptop", "electronics", "15.00", "2026-04-17T10:00:00Z");

        mvc.perform(get("/api/products/search")
                        .param("category", "books")
                        .param("name", "100%")
                        .param("minPrice", "10")
                        .param("maxPrice", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("100% Book"));
    }

    @Test
    void searchRejectsInvertedRange() throws Exception {
        mvc.perform(get("/api/products/search")
                        .param("minPrice", "100")
                        .param("maxPrice", "10"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listPageRejectsUnknownSortProperty() throws Exception {
        mvc.perform(get("/api/products").param("sort", "unknown,asc"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void priceRangeRejectsInvalidNumericParameterType() throws Exception {
        mvc.perform(get("/api/products/price-range")
                        .param("min", "abc")
                        .param("max", "10"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Parameter 'min' must be a valid BigDecimal"));
    }

    private void insertRaw(String name, String category, String price, String createdAt) {
        jdbcTemplate.update("""
                insert into products (name, category, price, created_at)
                values (?, ?, ?, ?)
                """,
                name,
                category,
                new BigDecimal(price),
                Timestamp.from(Instant.parse(createdAt))
        );
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }
}
