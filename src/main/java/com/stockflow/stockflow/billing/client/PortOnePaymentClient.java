package com.stockflow.stockflow.billing.client;

import com.stockflow.stockflow.billing.client.dto.PortOnePaymentResponse;
import com.stockflow.stockflow.billing.client.dto.PortOneCancellationResponse;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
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

    /** 같은 환불 시도의 외부 멱등 키로 전액 취소를 요청한다. */
    public PortOneCancellationResponse cancelPayment(
            String paymentId,
            String reason,
            String idempotencyKey
    ) {
        return restClient.post()
                .uri("/payments/{paymentId}/cancel", paymentId)
                .header("Idempotency-Key", "\"" + idempotencyKey + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CancelPaymentRequest(reason))
                .retrieve()
                .body(PortOneCancellationResponse.class);
    }

    private record CancelPaymentRequest(String reason) {
    }
}
