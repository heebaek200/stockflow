package com.stockflow.stockflow.billing.client.dto;

import com.stockflow.stockflow.billing.client.PortOnePaymentResponse;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class PortOnePaymentClient {

    private final RestClient restClient;

    public PortOnePaymentClient(
            RestClient.Builder builder,
            @Value("${portone.api-secret:${PORTONE_API_SECRET}}") String apiSecret
    ) {
        this.restClient = builder
                .baseUrl("https://api.portone.io")
                .defaultHeader(
                        HttpHeaders.AUTHORIZATION,
                        "PortOne " + apiSecret
                )
                .build();
    }

    // PortOne 결제 정보를 조회한다.
    public Optional<PortOnePaymentResponse> getPayment(String paymentId) {

        try {
            PortOnePaymentResponse response = restClient.get()
                    .uri("/payments/{paymentId}", paymentId)
                    .retrieve()
                    .body(PortOnePaymentResponse.class);

            return Optional.ofNullable(response);

        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        }
    }
}
