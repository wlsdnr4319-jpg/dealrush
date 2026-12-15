package com.dealrush.payment;

import org.springframework.web.client.RestClient;

/** 외부 PG(결제대행사) 승인 API 호출. 실제 PG 대신 mock-pg 서버(Node.js)를 호출한다. */
public class PaymentClient {

    private final RestClient restClient;

    public PaymentClient(RestClient restClient) {
        this.restClient = restClient;
    }

    public PaymentConfirmResponse confirm(Long orderId, long amount) {
        return restClient.post()
                .uri("/v1/payments/confirm")
                .body(new PaymentConfirmRequest(orderId, amount))
                .retrieve()
                .body(PaymentConfirmResponse.class);
    }
}
