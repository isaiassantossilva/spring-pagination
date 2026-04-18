package com.santos.spring_pagination.pagination;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

public record Cursor(Instant createdAt, Long id) {

    public String encode() {
        String raw = createdAt.toString() + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static Optional<Cursor> decode(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|", 2);
            if (parts.length != 2) {
                throw new IllegalArgumentException("expected '<instant>|<id>'");
            }
            return Optional.of(new Cursor(Instant.parse(parts[0]), Long.parseLong(parts[1])));
        } catch (RuntimeException e) {
            throw new InvalidCursorException(value, e);
        }
    }
}
