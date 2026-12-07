package com.stockflow.stockflow.billing.client.dto;

import com.stockflow.stockflow.billing.client.PortOnePaymentResponse;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

/** PortOne 결제 조회 API와 통신 */
@Component
public class PortOnePaymentClient {

    private final RestClient restClient;
    private final String storeId;

    public PortOnePaymentClient(
            RestClient.Builder builder,
            @Value("${PORTONE_STORE_ID:}") String storeId,
            @Value("${PORTONE_API_SECRET:}") String apiSecret
    ) {
        this.storeId = storeId;
        RestClient.Builder configured = builder.baseUrl("https://api.portone.io");
        if (apiSecret != null && !apiSecret.isBlank()) {
            configured.defaultHeader(HttpHeaders.AUTHORIZATION, "PortOne " + apiSecret);
        }
        this.restClient = configured.build();
    }

    /** PortOne 상점 식별자를 반환 */
    public String storeId() {
        return storeId;
    }

    /** PortOne 결제 정보를 조회 */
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
