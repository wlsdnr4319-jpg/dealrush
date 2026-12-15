package com.dealrush.product.dto;

import java.time.LocalDateTime;

public record ProductResponse(
        Long id,
        String name,
        int price,
        String categoryName,
        String sellerName,
        LocalDateTime createdAt
) {
}
