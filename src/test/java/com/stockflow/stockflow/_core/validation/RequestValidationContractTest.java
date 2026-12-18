package com.stockflow.stockflow._core.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.inventory.dto.InventoryRequest;
import com.stockflow.stockflow.inventory.dto.StockDeductionRequest;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest;
import com.stockflow.stockflow.inventory.dto.StockRevisionRequest;
import com.stockflow.stockflow.inventory.dto.StocktakeRequest;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.enums.ItemKind;
import com.stockflow.stockflow.ordering.dto.PurchaseRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.TurnoverSettingsRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 공통화 전후에 도메인별 요청 파서의 공개 오류 코드와 입력 경로가 동일한지 확인한다. */
class RequestValidationContractTest {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** 판매·출고·실사 모두 필드를 읽기 전에 최상위 자료형을 검사한다. */
    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "true"})
    void rejectsNonObjectInventoryBody(String input) {
        JsonNode body = JSON.readTree(input);
        invalidRequest(() -> StockDeductionRequest.sale(body));
        invalidRequest(() -> StockDeductionRequest.issue(body));
        invalidRequest(() -> StocktakeRequest.create(body));
    }

    @Test
    void keepsReasonTypeAndBlankErrorsSeparate() {
        invalidRequest(() -> new StockRevisionRequest.CancellationBody(JSON.readTree("1")).validated());
        fieldError(() -> new StockRevisionRequest.CancellationBody(JSON.readTree("\"  \"")).validated(),
                "reason", FieldErrorCode.REQUIRED);
        assertThat(new StockRevisionRequest.CancellationBody(JSON.readTree("\" 중복 입력 \""))
                .validated().reason()).isEqualTo("중복 입력");
    }

    /** 기본 템플릿도 수식 필드를 포함해야 하며 명시적 null은 허용한다. */
    @Test
    void distinguishesMissingTurnoverFormulaFromNull() {
        fieldError(() -> TurnoverSettingsRequest.parse(JSON.readTree("""
                {"templateCode":"NET_SALES"}
                """)), "customFormula", FieldErrorCode.REQUIRED);
        invalidRequest(() -> TurnoverSettingsRequest.parse(JSON.readTree("""
                {"templateCode":"NET_SALES","customFormula":1}
                """)));
        assertThat(TurnoverSettingsRequest.parse(JSON.readTree("""
                {"templateCode":"NET_SALES","customFormula":null}
                """)).customFormula()).isNull();
    }

    /** JSON 정수가 아닌 입력은 범위 검사 전에 형식 오류로 거절한다. */
    @ParameterizedTest
    @ValueSource(strings = {"\"1\"", "1.0", "1e0", "true", "[]", "{}"})
    void rejectsNonIntegerQuantity(String value) {
        JsonNode body = JSON.readTree("{\"itemId\":1,\"quantity\":" + value + "}");
        invalidRequest(() -> StockDeductionRequest.sale(body));
    }

    /** long 변환 시 값이 뒤집히거나 잘리는 경우를 막는다. */
    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "9223372036854775808", "-9223372036854775809"})
    void rejectsOutOfRangeCorrection(String value) {
        StockRevisionRequest.ReceiptCorrectionBody body = new StockRevisionRequest.ReceiptCorrectionBody(
                JSON.readTree(value), JSON.readTree("\"수량 확인\""));
        fieldError(body::validated, "quantity", FieldErrorCode.OUT_OF_RANGE);
    }

    /** 판매 수량과 다르게 실사 수량과 시작 버전은 0을 허용한다. */
    @Test
    void keepsStocktakeBoundaries() {
        StocktakeRequest.Create result = StocktakeRequest.create(JSON.readTree("""
                {"itemId":9223372036854775807,"countedQuantity":0,"expectedVersion":0}
                """));
        assertThat(result).isEqualTo(new StocktakeRequest.Create(Long.MAX_VALUE, 0, 0));
        fieldError(() -> StocktakeRequest.create(JSON.readTree("{\"itemId\":1}")),
                "countedQuantity", FieldErrorCode.REQUIRED);
    }

    /** 선택 금액은 누락과 null 모두 0이지만 출고 구분은 생략한 경우에만 false다. */
    @Test
    void distinguishesOptionalFields() {
        JsonNode base = JSON.readTree("{\"itemId\":1,\"quantity\":1}");
        assertThat(StockDeductionRequest.sale(base).amount()).isZero();
        assertThat(StockDeductionRequest.sale(JSON.readTree(
                "{\"itemId\":1,\"quantity\":1,\"amount\":null}")).amount()).isZero();
        assertThat(StockDeductionRequest.issue(base).loss()).isFalse();
        invalidRequest(() -> StockDeductionRequest.issue(JSON.readTree(
                "{\"itemId\":1,\"quantity\":1,\"loss\":null}")));
    }

    /** 품목의 필수 nullable 필드는 누락을 거절하고 명시적인 null만 허용한다. */
    @Test
    void distinguishesMissingPriceFromExplicitNull() {
        JsonNode nil = JSON.readTree("null");
        InventoryRequest.ItemBody missing = new InventoryRequest.ItemBody(
                "원두", InventoryUnit.G, ItemKind.INGREDIENT, null, nil, nil);
        fieldError(missing::validated, "defaultSaleUnitPrice", FieldErrorCode.REQUIRED);
        InventoryRequest.ItemBody explicit = new InventoryRequest.ItemBody(
                "원두", InventoryUnit.G, ItemKind.INGREDIENT, nil, nil, nil);
        assertThat(explicit.validated().price()).isNull();
    }

    /** 실입고 배열의 빈 값, 원소 타입 오류, 원래 배열 인덱스를 구분한다. */
    @Test
    void keepsReceiptErrorPaths() {
        JsonNode at = JSON.readTree("\"2026-12-18T09:00:00+09:00\"");
        fieldError(() -> new StockReceiptRequest.Body(at, JSON.readTree("[]")).validated(),
                "items", FieldErrorCode.REQUIRED);
        invalidRequest(() -> new StockReceiptRequest.Body(at, JSON.readTree("[false]")).validated());
        JsonNode items = JSON.readTree("""
                [{"itemId":2,"quantity":1},{"itemId":1,"quantity":9223372036854775808}]
                """);
        fieldError(() -> new StockReceiptRequest.Body(at, items).validated(),
                "items[1].quantity", FieldErrorCode.OUT_OF_RANGE);
    }

    /** 같은 존재하지 않는 날짜라도 발주와 추천은 서로 다른 오류 정책을 사용한다. */
    @Test
    void preservesDomainDateErrors() {
        invalidRequest(() -> new PurchaseRequest.OrderBody(
                JSON.readTree("1"), JSON.readTree("\"2026-02-29\""), JSON.readTree("[]")).validated());
        fieldError(() -> RecommendationRequest.parse(JSON.readTree("""
                {"itemId":1,"expectedReceiptOn":"2026-02-29"}
                """)), "expectedReceiptOn", FieldErrorCode.INVALID_FORMAT);
        fieldError(() -> new StockReceiptRequest.Body(
                JSON.readTree("\"2026-12-18T09:00:00\""), JSON.readTree("[]")).validated(),
                "receivedAt", FieldErrorCode.INVALID_FORMAT);
    }

    /** 템플릿의 타입 오류와 유효하지 않은 이름을 구분한다. */
    @Test
    void keepsTemplateEnumErrors() {
        invalidRequest(() -> TurnoverSettingsRequest.parse(JSON.readTree(
                "{\"templateCode\":0,\"customFormula\":null}")));
        fieldError(() -> TurnoverSettingsRequest.parse(JSON.readTree(
                "{\"templateCode\":\"UNKNOWN\",\"customFormula\":null}")),
                "templateCode", FieldErrorCode.INVALID_VALUE);
    }

    private static void invalidRequest(Executable action) {
        assertThat(assertThrows(BusinessException.class, action).code()).isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    private static void fieldError(Executable action, String field, FieldErrorCode code) {
        InvalidFieldException failure = assertThrows(InvalidFieldException.class, action);
        assertThat(failure.error().field()).isEqualTo(field);
        assertThat(failure.error().code()).isEqualTo(code);
    }
}
