package com.dealrush.order.dto;

import com.dealrush.order.Order;

public record OrderResponse(Long orderId, String status, long amount, String paymentKey) {

    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getId(), order.getStatus().name(), order.getAmount(), order.getPaymentKey());
    }
}
