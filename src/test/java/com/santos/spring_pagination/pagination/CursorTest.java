package com.santos.spring_pagination.pagination;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CursorTest {

    @Test
    void encodeDecodeRoundTrip() {
        Instant now = Instant.parse("2026-04-17T12:34:56.789Z");
        Cursor original = new Cursor(now, 42L);

        String encoded = original.encode();
        Optional<Cursor> decoded = Cursor.decode(encoded);

        assertThat(decoded).isPresent();
        assertThat(decoded.get().createdAt()).isEqualTo(now);
        assertThat(decoded.get().id()).isEqualTo(42L);
    }

    @Test
    void encodeIsUrlSafeBase64WithoutPadding() {
        Cursor cursor = new Cursor(Instant.parse("2026-01-01T00:00:00Z"), 1L);

        String encoded = cursor.encode();

        assertThat(encoded).doesNotContain("=", "+", "/");
    }

    @Test
    void decodeNullReturnsEmpty() {
        assertThat(Cursor.decode(null)).isEmpty();
    }

    @Test
    void decodeBlankReturnsEmpty() {
        assertThat(Cursor.decode("")).isEmpty();
        assertThat(Cursor.decode("   ")).isEmpty();
    }

    @Test
    void decodeMalformedBase64Throws400() {
        assertThatThrownBy(() -> Cursor.decode("not-valid-base64!!!"))
                .isInstanceOf(InvalidCursorException.class)
                .satisfies(ex -> assertThat(((InvalidCursorException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void decodeWithoutSeparatorThrows400() {
        String onlyInstant = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("2026-01-01T00:00:00Z".getBytes());

        assertThatThrownBy(() -> Cursor.decode(onlyInstant))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decodeInvalidInstantThrows400() {
        String bad = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("not-an-instant|1".getBytes());

        assertThatThrownBy(() -> Cursor.decode(bad))
                .isInstanceOf(InvalidCursorException.class);
    }

    @Test
    void decodeInvalidIdThrows400() {
        String bad = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("2026-01-01T00:00:00Z|not-a-number".getBytes());

        assertThatThrownBy(() -> Cursor.decode(bad))
                .isInstanceOf(InvalidCursorException.class);
    }
}
