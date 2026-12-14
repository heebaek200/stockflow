package com.stockflow.stockflow.recommendation;

import static org.assertj.core.api.Assertions.*;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 반올림 전 분모와 허용 문법의 계약을 검증한다. */
class TurnoverFormulaTest {
    private final Map<String, Value> values = Map.of("NET_SALES", Value.of(10),
            "CONSUMPTION_ISSUES", Value.of(0),
            "AVERAGE_CLOSING_STOCK", Value.of(10).divide(Value.of(3)));
    @Test void 평균과회전율은응답시에만반올림한다() {
        assertThat(values.get("AVERAGE_CLOSING_STOCK").display()).isEqualByComparingTo("3.3333");
        assertThat(TurnoverFormula.evaluate("NET_SALES / AVERAGE_CLOSING_STOCK", values).display())
                .isEqualByComparingTo("3");
        assertThatThrownBy(() -> TurnoverFormula.evaluate("1 / (AVERAGE_CLOSING_STOCK * 3 - 10)", values))
                .isInstanceOf(ArithmeticException.class);
    }
    @Test void 우선순위와단항부호및정상영을구분한다() {
        assertThat(TurnoverFormula.evaluate("-(2 + 3) * -2 + 6 / +3", values).display()).isEqualByComparingTo("12");
        assertThat(TurnoverFormula.evaluate("NET_SALES - 10", values).display()).isEqualTo(BigDecimal.ZERO);
        TurnoverFormula.validate("1 / 0"); // 문법은 유효하고 계산만 불가하다.
    }
    @Test void 미허용입력을거절한다() {
        for (String formula : new String[]{".5", "1.", "1e2", "foo", "Math.abs(1)", "1;2", "(1", "1 2", "", "2**3"}) {
            assertThatThrownBy(() -> TurnoverFormula.validate(formula)).as(formula)
                    .isInstanceOf(com.stockflow.stockflow._core.error.InvalidFieldException.class);
        }
    }
}
