package com.dealrush.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dealrush.common.BusinessException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class ProductCursorTest {

    @Test
    void 커서를_인코딩하고_다시_디코딩하면_같은_값이다() {
        ProductCursor cursor = new ProductCursor(LocalDateTime.of(2026, 10, 16, 23, 20, 50, 123_000), 999_986L);

        ProductCursor decoded = ProductCursor.decode(cursor.encode());

        assertThat(decoded).isEqualTo(cursor);
    }

    @Test
    void 인코딩된_커서는_URL_에_그대로_쓸_수_있다() {
        String encoded = new ProductCursor(LocalDateTime.of(2026, 1, 1, 0, 0), 1L).encode();

        assertThat(encoded).matches("[A-Za-z0-9_-]+");
    }

    @Test
    void 잘못된_커서는_400_예외() {
        assertThatThrownBy(() -> ProductCursor.decode("not-a-cursor"))
                .isInstanceOf(BusinessException.class);
    }
}
