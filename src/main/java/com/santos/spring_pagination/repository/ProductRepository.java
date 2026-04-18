package com.santos.spring_pagination.repository;

import com.santos.spring_pagination.entity.Product;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.Window;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Repository
public interface ProductRepository
        extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    // ---- Page<T> (OFFSET + COUNT) -----------------------------------------

    Page<Product> findByCategoryIgnoreCase(String category, Pageable pageable);

    Page<Product> findByNameContainingIgnoreCase(String name, Pageable pageable);

    Page<Product> findByCategoryIgnoreCaseAndNameContainingIgnoreCase(
            String category, String name, Pageable pageable);

    // ---- Slice<T> (OFFSET, sem COUNT) -------------------------------------

    Slice<Product> findSliceByCategoryIgnoreCase(String category, Pageable pageable);

    Slice<Product> findSliceByNameContainingIgnoreCase(String name, Pageable pageable);

    Slice<Product> findSliceByCategoryIgnoreCaseAndNameContainingIgnoreCase(
            String category, String name, Pageable pageable);

    Slice<Product> findSliceBy(Pageable pageable);

    // ---- Keyset manual (cursor via JPQL) ----------------------------------

    @Query("""
            select p from Product p
            order by p.createdAt desc, p.id desc
            """)
    List<Product> findFirstPageKeyset(Limit limit);

    @Query("""
            select p from Product p
            where p.createdAt < :createdAt
               or (p.createdAt = :createdAt and p.id < :id)
            order by p.createdAt desc, p.id desc
            """)
    List<Product> findNextPageKeyset(
            @Param("createdAt") Instant createdAt,
            @Param("id") Long id,
            Limit limit
    );

    // ---- Window<T> + ScrollPosition ---------------------------------------

    Window<Product> findByCategoryIgnoreCaseOrderByCreatedAtDescIdDesc(
            String category,
            ScrollPosition position,
            Limit limit
    );

    Window<Product> findAllByOrderByCreatedAtDescIdDesc(
            ScrollPosition position,
            Limit limit
    );

    // ---- @Query com countQuery explícito ----------------------------------

    @Query(
            value = """
                    select p from Product p
                    where p.price between :min and :max
                    """,
            countQuery = """
                    select count(p) from Product p
                    where p.price between :min and :max
                    """
    )
    Page<Product> findByPriceRange(
            @Param("min") BigDecimal min,
            @Param("max") BigDecimal max,
            Pageable pageable
    );
}
