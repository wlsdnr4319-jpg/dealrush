package com.dealrush.product.dto;

import java.util.List;

/** [v2] 커서 페이지 응답. 전체 건수 대신 다음 페이지 존재 여부와 다음 커서만 준다. */
public record ProductSliceResponse(
        List<ProductResponse> content,
        boolean hasNext,
        String nextCursor
) {
}
