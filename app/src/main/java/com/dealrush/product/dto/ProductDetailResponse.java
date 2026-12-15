package com.dealrush.product.dto;

import java.time.LocalDateTime;

public record ProductDetailResponse(
        Long id,
        String name,
        int price,
        int stock,
        String status,
        String description,
        String categoryName,
        String sellerName,
        String sellerGrade,
        LocalDateTime createdAt
) {
}
