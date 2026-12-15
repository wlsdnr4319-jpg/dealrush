package com.dealrush.payment;

import java.net.http.HttpClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
}
