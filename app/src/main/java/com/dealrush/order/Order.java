package com.dealrush.order;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "orders")
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;

    private Long productId;

    private int quantity;

    private long amount;

    @Enumerated(EnumType.STRING)
    private OrderStatus status;

    private String paymentKey;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    protected Order() {
    }

    public static Order pending(Long userId, Long productId, int quantity, long amount) {
        Order order = new Order();
        order.userId = userId;
        order.productId = productId;
        order.quantity = quantity;
        order.amount = amount;
        order.status = OrderStatus.PENDING;
        order.createdAt = LocalDateTime.now();
        order.updatedAt = order.createdAt;
        return order;
    }

    public void markPaid(String paymentKey) {
        this.status = OrderStatus.PAID;
        this.paymentKey = paymentKey;
        this.updatedAt = LocalDateTime.now();
    }

    public void cancel() {
        this.status = OrderStatus.CANCELED;
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getProductId() {
        return productId;
    }

    public int getQuantity() {
        return quantity;
    }

    public long getAmount() {
        return amount;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public String getPaymentKey() {
        return paymentKey;
    }
}
