package com.stockflow.stockflow.ordering;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.ordering.dto.PurchaseRequest.OrderBody;
import com.stockflow.stockflow.ordering.dto.PurchaseRequest.SupplierBody;
import com.stockflow.stockflow.ordering.dto.PurchaseRequest.SupplierValues;
import com.stockflow.stockflow.ordering.service.PurchaseService.OrderInput;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** 거래처와 발주 요청을 실제 JSON에서 읽어 공통 검증과 DTO 연결을 확인한다. */
class PurchaseRequestTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void distinguishesMissingContactFromExplicitNull() {
        SupplierBody missing = JSON.readValue("""
                {"name":"나루"}
                """, SupplierBody.class);
        InvalidFieldException failure = assertThrows(InvalidFieldException.class, missing::validated);
        assertThat(failure.error().field()).isEqualTo("contact");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.REQUIRED);

        SupplierBody cleared = JSON.readValue("""
                {"name":" 나루 ","contact":null}
                """, SupplierBody.class);
        assertThat(cleared.validated()).isEqualTo(new SupplierValues("나루", null));
    }

    @Test
    void rejectsNumericContactAndBlankName() {
        SupplierBody numeric = JSON.readValue("""
                {"name":"나루","contact":123}
                """, SupplierBody.class);
        assertThat(assertThrows(BusinessException.class, numeric::validated).code())
                .isEqualTo(ErrorCode.INVALID_REQUEST);
        SupplierBody blank = JSON.readValue("""
                {"name":"   ","contact":null}
                """, SupplierBody.class);
        InvalidFieldException failure = assertThrows(InvalidFieldException.class, blank::validated);
        assertThat(failure.error().field()).isEqualTo("name");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
    }

    @Test
    void acceptsLeapDayAndMaximumQuantity() {
        OrderInput order = JSON.readValue("""
                {"supplierId":1,"orderedOn":"2024-02-29","items":[{"itemId":7,"quantity":9223372036854775807}]}
                """, OrderBody.class).validated();
        assertThat(order.orderedOn()).isEqualTo("2024-02-29");
        assertThat(order.items().getFirst().quantity()).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void reportsMissingDateBeforeMalformedArray() {
        OrderBody body = JSON.readValue("""
                {"supplierId":1,"orderedOn":null,"items":false}
                """, OrderBody.class);
        InvalidFieldException failure = assertThrows(InvalidFieldException.class, body::validated);
        assertThat(failure.error().field()).isEqualTo("orderedOn");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.REQUIRED);
    }

    @Test
    void reportsOverflowAtOriginalIndexBeforeBusinessValidation() {
        // 첫 행의 수량 0은 서비스 검증 대상이다. 두 번째 행의 변환 오류가 먼저 반환된다.
        OrderBody body = JSON.readValue("""
                {"supplierId":1,"orderedOn":"2026-12-18","items":[
                  {"itemId":2,"quantity":0},{"itemId":3,"quantity":9223372036854775808}]}
                """, OrderBody.class);
        InvalidFieldException failure = assertThrows(InvalidFieldException.class, body::validated);
        assertThat(failure.error().field()).isEqualTo("items[1].quantity");
        assertThat(failure.error().code()).isEqualTo(FieldErrorCode.OUT_OF_RANGE);
        assertThat(failure.error().message()).isEqualTo("입력값을 확인해 주세요.");
    }
}
