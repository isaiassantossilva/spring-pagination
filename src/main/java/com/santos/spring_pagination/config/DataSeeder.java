package com.santos.spring_pagination.config;

import com.santos.spring_pagination.entity.Product;
import com.santos.spring_pagination.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.stream.IntStream;

@Slf4j
@Configuration
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

    private static final List<String> CATEGORIES = List.of(
            "Books", "Electronics", "Clothing", "Kitchen", "Toys"
    );
    private static final BigDecimal BASE_PRICE = new BigDecimal("9.99");

    private final ProductRepository productRepository;

    @Override
    public void run(String... args) {
        if (productRepository.count() > 0) {
            log.info("Products already seeded, skipping.");
            return;
        }

        Instant now = Instant.now();
        List<Product> products = IntStream.rangeClosed(1, 75)
                .mapToObj(i -> Product.builder()
                        .name("Product " + i)
                        .category(CATEGORIES.get(i % CATEGORIES.size()))
                        .price(BASE_PRICE.add(BigDecimal.valueOf(i)))
                        .createdAt(now.minus(i, ChronoUnit.HOURS))
                        .build())
                .toList();

        productRepository.saveAll(products);
        log.info("Seeded {} products.", products.size());
    }
}
