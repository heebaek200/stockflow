package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.inventory.enums.BusinessDayType;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.Calculation;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse.DayTypeDemand;
import com.stockflow.stockflow.recommendation.enums.RecommendationSource;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 발주 추천 계산 결과를 API 응답과 스냅샷 저장에 사용할 형태로 조립한다.
 * 이미 확정된 권장 발주량은 다시 계산하거나 변경하지 않는다.
 */
final class RecommendationResultFactory {

    private RecommendationResultFactory() {}

    /**
     * 추천 산정 당시의 품목 설정, 소비 표본, 현재고와 계산 결과를 결합한다.
     * 수량 산출에 성공한 경우에만 호출한다.
     */
    static RecommendationSnapshotWriter.Result create(
            RecommendationInputs.Data data,
            RecommendationForecast forecast,
            RecommendationOrderPlan.Result plan,
            RecommendationCalendar calendar,
            LocalDate today) {

        // 추천 실행일을 기준으로 다음 달 전체 수요를 날짜 유형별로 계산한다.
        Map<BusinessDayType, Value> monthlyDemand =
                forecast.nextMonthDemand(today, calendar);

        // 내부 계산값을 API에서 사용하는 날짜 유형별 응답 목록으로 변환한다.
        List<DayTypeDemand> dayTypeDemands =
                toDayTypeDemands(monthlyDemand);

        // 추천 실행 당시의 재고와 설정을 보존한다.
        // 이후 품목 설정이 변경돼도 기존 추천의 계산 근거는 유지된다.
        Calculation calculation = new Calculation(
                data.balance().getQuantity(),
                plan.coverageConsumption().display(),
                plan.availableStock().display(),
                plan.safetyStock().display(),
                data.consumption().size(),
                data.receiptCount(),
                data.settings(),
                forecast.sourceKey());

        // 외부 AI 호출 없이 서버 계산 결과를 기반으로 기본 설명을 생성한다.
        String explanation = createExplanation(
                forecast.source(),
                plan.recommendedQuantity(),
                data.settings().coverageDays(),
                data.item().getBaseUnit().name());

        // 스냅샷 저장과 API 응답에서 동일한 결과를 사용한다.
        return new RecommendationSnapshotWriter.Result(
                plan.recommendedQuantity(),
                forecast.source(),
                calculation,
                dayTypeDemands,
                plan.warnings(),
                explanation);
    }

    /**
     * 평일·주말·공휴일별 예상 소모량을 응답 DTO로 변환한다.
     * 해당 날짜 유형이 없는 경우에도 기존 합산 결과인 0을 유지한다.
     */
    private static List<DayTypeDemand> toDayTypeDemands(
            Map<BusinessDayType, Value> monthlyDemand) {

        List<DayTypeDemand> result = new ArrayList<>();

        // 기존 열거형의 선언 순서를 사용해 응답 순서를 일정하게 유지한다.
        for (BusinessDayType dayType : BusinessDayType.values()) {
            Value quantity = monthlyDemand.get(dayType);

            // 모든 산술 계산이 끝난 뒤 응답용 숫자로 변환한다.
            result.add(new DayTypeDemand(
                    dayType,
                    quantity.display()));
        }

        // 반환 이후 응답 목록이 외부에서 변경되지 않도록 보호한다.
        return List.copyOf(result);
    }

    /**
     * 추천에 사용한 데이터 출처와 권장 발주량을 기본 설명으로 제공한다.
     * AI 설명 기능이 없어도 사용자가 추천 결과를 확인할 수 있게 한다.
     */
    private static String createExplanation(
            RecommendationSource source,
            long recommendedQuantity,
            int coverageDays,
            String unit) {

        // 추천 근거에 따라 매장 이력과 상권 참고량을 구분해 안내한다.
        String basis = switch (source) {
            case STORE_HISTORY -> "매장 소비 이력";
            case AREA_REFERENCE -> "상권 참고량";
        };

        // 산출에 성공했지만 추가 발주가 필요하지 않은 경우다.
        if (recommendedQuantity == 0) {
            return "%s을 기준으로 %d일간의 예상 소모량과 안전재고를 계산한 결과, 추가 발주가 필요하지 않습니다."
                    .formatted(basis, coverageDays);
        }

        // 최종 발주 단위 올림까지 완료된 수량을 그대로 안내한다.
        return "%s을 기준으로 %d일간의 예상 소모량과 안전재고를 반영한 권장 추가 발주량은 %d %s입니다."
                .formatted(basis, coverageDays, recommendedQuantity, unit);
    }
}