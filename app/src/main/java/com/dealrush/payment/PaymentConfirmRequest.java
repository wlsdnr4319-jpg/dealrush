package com.dealrush.payment;

public record PaymentConfirmRequest(Long orderId, long amount) {
}
