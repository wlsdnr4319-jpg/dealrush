package com.dealrush.product.dto;

import java.util.List;

/** [v1] OFFSET 페이지 응답. 전체 건수(totalElements)를 매번 계산한다. */
public record ProductPageResponse(
        List<ProductResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
