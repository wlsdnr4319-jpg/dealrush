package com.dealrush.order;

import com.dealrush.common.BusinessException;
import com.dealrush.order.dto.OrderRequest;
import com.dealrush.order.dto.OrderResponse;
import com.dealrush.product.ProductRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** [v2] 주문의 DB 작업만 짧은 트랜잭션들로 나눈다. 외부 호출은 여기 들어오지 않는다. */
@Service
public class OrderTxService {

    private final ProductRepository productRepository;
    private final OrderRepository orderRepository;

    public OrderTxService(ProductRepository productRepository, OrderRepository orderRepository) {
        this.productRepository = productRepository;
        this.orderRepository = orderRepository;
    }

    /** TX1: 재고 차감 + 결제 대기 주문 생성 */
    @Transactional
    public Order createPendingOrder(OrderRequest request) {
        int price = productRepository.findPriceById(request.productId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "상품이 없습니다"));
        if (productRepository.decreaseStock(request.productId(), request.quantity()) == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "OUT_OF_STOCK", "재고가 부족합니다");
        }
        return orderRepository.save(
                Order.pending(request.userId(), request.productId(), request.quantity(), (long) price * request.quantity()));
    }

    /** TX2: 결제 완료 처리 */
    @Transactional
    public OrderResponse completePayment(Long orderId, String paymentKey) {
        Order order = orderRepository.findById(orderId).orElseThrow();
        order.markPaid(paymentKey);
        return OrderResponse.from(order);
    }

    /** 보상 트랜잭션: 결제 실패 시 재고 복구 + 주문 취소 */
    @Transactional
    public void cancel(Long orderId) {
        Order order = orderRepository.findById(orderId).orElseThrow();
        productRepository.increaseStock(order.getProductId(), order.getQuantity());
        order.cancel();
    }
}
