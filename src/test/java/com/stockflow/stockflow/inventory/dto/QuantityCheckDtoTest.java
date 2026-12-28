package com.stockflow.stockflow.inventory.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stockflow.stockflow._core.error.InvalidFieldException;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class QuantityCheckDtoTest {
    private final JsonMapper json = JsonMapper.builder().build();

    /** 비교 요청에는 실제 입고 시각이 없어도 등록과 같은 품목 순서와 수량을 보존한다. */
    @Test
    void checksReceiptLinesWithoutReceiptTime() {
        StockReceiptRequest.QuantityCheck request = json.readValue("""
                {"items":[{"itemId":8,"quantity":30000},{"itemId":2,"quantity":100}]}
                """, StockReceiptRequest.QuantityCheck.class);
        assertThat(request.validated()).containsExactly(
                new StockReceiptRequest.Line(0, 8, 30000),
                new StockReceiptRequest.Line(1, 2, 100));
    }

    /** 범위를 벗어난 수량은 원래 요청 배열의 위치로 안내한다. */
    @Test
    void preservesInvalidQuantityPath() {
        StockReceiptRequest.QuantityCheck request = json.readValue("""
                {"items":[{"itemId":8,"quantity":1},{"itemId":2,"quantity":9223372036854775808}]}
                """, StockReceiptRequest.QuantityCheck.class);
        assertThatThrownBy(request::validated).isInstanceOfSatisfying(InvalidFieldException.class,
                error -> assertThat(error.error().field()).isEqualTo("items[1].quantity"));
    }

    /** 판매 금액과 관계없이 입력 품목과 수량만 비교한다. */
    @Test
    void checksSaleWithoutAmount() {
        assertThat(StockDeductionRequest.quantityCheck(json.readTree("""
                {"itemId":7,"quantity":13}
                """))).isEqualTo(new StockDeductionRequest.QuantityCheck(7, 13));
    }

    /** 점원용 응답은 경고 여부 외의 필드를 null로도 노출하지 않는다. */
    @Test
    void serializesOnlyWarningForStaff() {
        for (boolean warning : List.of(true, false)) {
            assertThat(json.writeValueAsString(new QuantityCheckResponse.Sale(warning, null, null)))
                    .isEqualTo("{\"warning\":" + warning + "}");
        }
    }

    /** 점주에게 제공하는 판매 중앙값과 배수의 소수 부분을 보존한다. */
    @Test
    void includesOwnerWarningDetails() {
        QuantityCheckResponse.Sale sale = new QuantityCheckResponse.Sale(
                true, new BigDecimal("2.5"), new BigDecimal("5.2"));
        assertThat(json.readTree(json.writeValueAsString(sale))).isEqualTo(json.readTree("""
                {"warning":true,"medianQuantity":2.5,"multiple":5.2}
                """));
    }
}
