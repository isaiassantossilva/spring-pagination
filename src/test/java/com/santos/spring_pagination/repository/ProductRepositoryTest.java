package com.santos.spring_pagination.repository;

import com.santos.spring_pagination.entity.Product;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
class ProductRepositoryTest {

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private TestEntityManager em;

    private Instant baseline;

    @BeforeEach
    void seed() {
        baseline = Instant.parse("2026-04-17T12:00:00Z");
        persist("Book One", "Books", "10.00", 1);
        persist("Book Two", "Books", "20.00", 2);
        persist("Laptop", "Electronics", "1500.00", 3);
        persist("Phone", "Electronics", "999.00", 4);
        persist("T-Shirt", "Clothing", "25.00", 5);
        em.flush();
        em.clear();
    }

    private void persist(String name, String category, String price, int hoursAgo) {
        em.persist(Product.builder()
                .name(name)
                .category(category)
                .price(new BigDecimal(price))
                .createdAt(baseline.minus(hoursAgo, ChronoUnit.HOURS))
                .build());
    }

    private void persistLegacy(String name, String category, String price, int hoursAgo) {
        em.getEntityManager().createNativeQuery("""
                insert into products (name, category, price, created_at)
                values (?, ?, ?, ?)
                """)
                .setParameter(1, name)
                .setParameter(2, category)
                .setParameter(3, new BigDecimal(price))
                .setParameter(4, baseline.minus(hoursAgo, ChronoUnit.HOURS))
                .executeUpdate();
        em.flush();
        em.clear();
    }

    // ---- Page<T> ---------------------------------------------------------

    @Test
    void findByCategoryReturnsMatchingPage() {
        Page<Product> page = productRepository.findByCategoryIgnoreCase("books", PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Product::getCategory)
                .containsOnly("books");
    }

    @Test
    void findByCategoryIgnoreCaseMatchesLegacyMixedCaseData() {
        persistLegacy("Legacy Book", "Books", "30.00", 6);

        Page<Product> page = productRepository.findByCategoryIgnoreCase("books", PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(Product::getName)
                .contains("Legacy Book");
    }

    @Test
    void findByNameContainingIgnoreCaseMatchesPartial() {
        Page<Product> page = productRepository.findByNameContainingIgnoreCase("book", PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(Product::getName)
                .containsExactlyInAnyOrder("Book One", "Book Two");
    }

    @Test
    void findByCategoryAndNameCombinedFiltersBoth() {
        Page<Product> page = productRepository
                .findByCategoryIgnoreCaseAndNameContainingIgnoreCase("books", "one", PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(1);
        assertThat(page.getContent().get(0).getName()).isEqualTo("Book One");
    }

    // ---- Slice<T> --------------------------------------------------------

    @Test
    void findSliceByReturnsSliceWithoutCount() {
        Slice<Product> slice = productRepository.findSliceBy(PageRequest.of(0, 2, Sort.by("id")));

        assertThat(slice.getContent()).hasSize(2);
        assertThat(slice.hasNext()).isTrue();
    }

    @Test
    void findSliceByCategoryOnlyReturnsCategory() {
        Slice<Product> slice = productRepository
                .findSliceByCategoryIgnoreCase("electronics", PageRequest.of(0, 10));

        assertThat(slice.getContent()).extracting(Product::getCategory)
                .containsOnly("electronics");
    }

    // ---- Keyset JPQL -----------------------------------------------------

    @Test
    void findFirstPageKeysetRespectsLimitAndOrdering() {
        List<Product> rows = productRepository.findFirstPageKeyset(Limit.of(3));

        assertThat(rows).hasSize(3);
        assertThat(rows).isSortedAccordingTo(
                (a, b) -> b.getCreatedAt().compareTo(a.getCreatedAt())
        );
    }

    @Test
    void findNextPageKeysetContinuesFromCursor() {
        List<Product> firstPage = productRepository.findFirstPageKeyset(Limit.of(2));
        Product lastOfFirst = firstPage.get(firstPage.size() - 1);

        List<Product> nextPage = productRepository.findNextPageKeyset(
                lastOfFirst.getCreatedAt(), lastOfFirst.getId(), Limit.of(2));

        assertThat(nextPage).isNotEmpty();
        assertThat(nextPage).extracting(Product::getId)
                .doesNotContain(lastOfFirst.getId());
        assertThat(nextPage.get(0).getCreatedAt()).isBefore(lastOfFirst.getCreatedAt());
    }

    // ---- Window<T> + ScrollPosition --------------------------------------

    @Test
    void windowInitialScrollReturnsFirstBatchSorted() {
        Window<Product> window = productRepository.findAllByOrderByCreatedAtDescIdDesc(
                ScrollPosition.keyset(), Limit.of(2));

        assertThat(window.getContent()).hasSize(2);
        assertThat(window.hasNext()).isTrue();
    }

    @Test
    void windowForwardScrollAdvancesPastCursor() {
        Window<Product> first = productRepository.findAllByOrderByCreatedAtDescIdDesc(
                ScrollPosition.keyset(), Limit.of(2));
        Product last = first.getContent().get(first.size() - 1);

        ScrollPosition next = ScrollPosition.forward(Map.of(
                "createdAt", last.getCreatedAt(),
                "id", last.getId()
        ));

        Window<Product> second = productRepository.findAllByOrderByCreatedAtDescIdDesc(next, Limit.of(2));

        assertThat(second.getContent()).extracting(Product::getId)
                .doesNotContain(last.getId());
    }

    @Test
    void windowByCategoryFiltersCategory() {
        Window<Product> window = productRepository
                .findByCategoryIgnoreCaseOrderByCreatedAtDescIdDesc("books", ScrollPosition.keyset(), Limit.of(10));

        assertThat(window.getContent()).extracting(Product::getCategory)
                .containsOnly("books");
    }

    // ---- @Query com countQuery -------------------------------------------

    @Test
    void findByPriceRangeRespectsBoundsAndCount() {
        Page<Product> page = productRepository.findByPriceRange(
                new BigDecimal("20.00"), new BigDecimal("1000.00"), PageRequest.of(0, 10));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(Product::getPrice)
                .allSatisfy(p -> assertThat(p).isBetween(new BigDecimal("20.00"), new BigDecimal("1000.00")));
    }

    // ---- Specifications --------------------------------------------------

    @Test
    void specificationCombinesFilters() {
        Specification<Product> spec = Specification.allOf(
                ProductSpecifications.hasCategory("Electronics"),
                ProductSpecifications.priceGreaterThanOrEqual(new BigDecimal("1000.00"))
        );

        List<Product> results = productRepository.findAll(spec);

        assertThat(results).hasSize(1);
        assertThat(results.get(0).getName()).isEqualTo("Laptop");
    }

    @Test
    void specificationUnrestrictedWhenAllFiltersAbsent() {
        Specification<Product> spec = Specification.allOf(
                ProductSpecifications.hasCategory(null),
                ProductSpecifications.nameContains(""),
                ProductSpecifications.priceGreaterThanOrEqual(null),
                ProductSpecifications.priceLessThanOrEqual(null)
        );

        List<Product> results = productRepository.findAll(spec);

        assertThat(results).hasSize(5);
    }
}
