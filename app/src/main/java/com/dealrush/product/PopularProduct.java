package com.dealrush.product;

public record PopularProduct(
        Long productId,
        String name,
        int price,
        long orderCount,
        long totalQuantity
) {
}
