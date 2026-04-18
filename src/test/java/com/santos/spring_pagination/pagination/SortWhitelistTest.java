package com.santos.spring_pagination.pagination;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SortWhitelistTest {

    @Test
    void validateAcceptsKnownSortProperties() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by("createdAt").descending().and(Sort.by("price")));

        Pageable validated = SortWhitelist.validate(pageable, SortWhitelist.PRODUCT_FIELDS);

        assertThat(validated).isSameAs(pageable);
    }

    @Test
    void validateRejectsUnknownSortProperties() {
        Pageable pageable = PageRequest.of(0, 10, Sort.by("dropTable"));

        assertThatThrownBy(() -> SortWhitelist.validate(pageable, SortWhitelist.PRODUCT_FIELDS))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unknown sort property: dropTable");
    }
}
