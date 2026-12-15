package com.dealrush.product;

import com.dealrush.common.BusinessException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import org.springframework.http.HttpStatus;

/**
 * 커서 페이징의 "마지막으로 본 위치". 정렬 기준 (created_at DESC, id DESC) 두 값을 담는다.
 * created_at 이 같은 상품이 있어도 id 로 순서가 확정되므로 누락·중복이 없다.
 */
public record ProductCursor(LocalDateTime createdAt, Long id) {

    public String encode() {
        String raw = createdAt + "|" + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    public static ProductCursor decode(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            int sep = raw.lastIndexOf('|');
            return new ProductCursor(LocalDateTime.parse(raw.substring(0, sep)), Long.parseLong(raw.substring(sep + 1)));
        } catch (RuntimeException e) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_CURSOR", "잘못된 커서입니다");
        }
    }
}
