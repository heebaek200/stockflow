package com.stockflow.stockflow.billing.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/* 결제사 통신에 사용할 RestClient.Builder 등록 */
@Configuration
public class BillingRestClientConfig {

    @Bean
    public RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }
}