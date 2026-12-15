package com.dealrush.order;

import com.dealrush.common.BusinessException;
import com.dealrush.order.dto.OrderRequest;
import com.dealrush.order.dto.OrderResponse;
import com.dealrush.payment.PaymentClient;
import com.dealrush.payment.PaymentConfirmResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/**
 * [v2 - 개선] 주문 생성. 트랜잭션 밖에서 PG 를 호출한다.
 *
 *   TX1(재고 차감·주문 생성, 수 ms) → PG 승인(트랜잭션 없음, 타임아웃 2초) → TX2(결제 완료, 수 ms)
 *
 * DB 커넥션은 TX1·TX2 동안만 잠깐 쓰고 바로 반납한다. (단, OSIV 가 켜져 있으면
 * 요청이 끝날 때까지 커넥션을 반납하지 않으므로 spring.jpa.open-in-view=false 가 함께 필요하다.)
 */
@Service
public class OrderFacadeV2 {

    private static final Logger log = LoggerFactory.getLogger(OrderFacadeV2.class);

    private final OrderTxService orderTxService;
    private final PaymentClient paymentClient;

    public OrderFacadeV2(OrderTxService orderTxService, PaymentClient paymentClient) {
        this.orderTxService = orderTxService;
        this.paymentClient = paymentClient;
    }

    public OrderResponse placeOrder(OrderRequest request) {
        Order order = orderTxService.createPendingOrder(request);
        PaymentConfirmResponse payment;
        try {
            payment = paymentClient.confirm(order.getId(), order.getAmount());
        } catch (RestClientException e) {
            // 타임아웃이면 PG 쪽 승인 여부를 알 수 없다. 실서비스에서는 PG 조회 API 로 확인하거나
            // 망취소를 요청해야 한다. 여기서는 주문을 취소하고 재고를 되돌린다.
            log.warn("payment failed orderId={} cause={}", order.getId(), e.getMessage());
            orderTxService.cancel(order.getId());
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_FAILED", "결제 승인에 실패했습니다");
        }
        return orderTxService.completePayment(order.getId(), payment.paymentKey());
    }
}
