package com.dealrush.payment;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class PaymentClientConfig {

    /** [v1] 타임아웃을 따로 지정하지 않은 클라이언트. PG 가 느려지면 그만큼 그대로 기다린다. */
    @Bean
    public PaymentClient legacyPaymentClient(@Value("${pg.base-url}") String baseUrl) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .build();
        RestClient restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(new JdkClientHttpRequestFactory(httpClient))
                .build();
        return new PaymentClient(restClient);
    }

    /**
     * [v2] 연결 1초 / 응답 2초 타임아웃. PG 가 느려져도 우리 서버의 스레드가 무한정 묶이지 않는다.
     * (PG 평소 응답 300~700ms 의 약 3배를 상한으로 둠)
     */
    @Bean
    @Primary
    public PaymentClient paymentClient(@Value("${pg.base-url}") String baseUrl,
                                       @Value("${pg.connect-timeout}") Duration connectTimeout,
                                       @Value("${pg.read-timeout}") Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        RestClient restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
        return new PaymentClient(restClient);
    }
}
