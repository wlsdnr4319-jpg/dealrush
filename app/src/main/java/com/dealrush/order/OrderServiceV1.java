package com.dealrush.order;

import com.dealrush.common.BusinessException;
import com.dealrush.order.dto.OrderRequest;
import com.dealrush.order.dto.OrderResponse;
import com.dealrush.payment.PaymentClient;
import com.dealrush.payment.PaymentConfirmResponse;
import com.dealrush.product.ProductRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [v1 - 문제 재현용] 주문 생성.
 * 재고 차감 → 주문 저장 → 외부 PG 승인 → 결제 완료 처리를 하나의 트랜잭션으로 묶었다.
 * PG 응답을 기다리는 수백 ms 동안 DB 커넥션을 계속 붙잡고 있는다.
 */
@Service
public class OrderServiceV1 {

    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;
    private final PaymentClient paymentClient;

    public OrderServiceV1(ProductRepository productRepository, OrderRepository orderRepository,
                          @Qualifier("legacyPaymentClient") PaymentClient paymentClient) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
        this.paymentClient = paymentClient;
    }

    @Transactional
    public OrderResponse placeOrder(OrderRequest request) {
        int price = productRepository.findPriceById(request.productId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "상품이 없습니다"));
        if (productRepository.decreaseStock(request.productId(), request.quantity()) == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "OUT_OF_STOCK", "재고가 부족합니다");
        }
        Order order = orderRepository.save(
                Order.pending(request.userId(), request.productId(), request.quantity(), (long) price * request.quantity()));

        // 트랜잭션 안에서 외부 API 호출 (네트워크 대기 시간 = 커넥션 점유 시간)
        PaymentConfirmResponse payment = paymentClient.confirm(order.getId(), order.getAmount());

        order.markPaid(payment.paymentKey());
        return OrderResponse.from(order);
    }
}
