package com.santos.spring_pagination.pagination;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

public final class SortWhitelist {

    public static final Set<String> PRODUCT_FIELDS = Set.of(
            "id", "name", "category", "price", "createdAt"
    );

    private SortWhitelist() {
    }

    public static Pageable validate(Pageable pageable, Set<String> allowed) {
        pageable.getSort().forEach(order -> {
            if (!allowed.contains(order.getProperty())) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unknown sort property: " + order.getProperty()
                );
            }
        });
        return pageable;
    }
}
