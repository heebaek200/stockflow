package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationOrderPlan.Consumption;
import com.stockflow.stockflow.recommendation.service.RecommendationSnapshotWriter.Result;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 발주 추천 계산과 산정 근거 저장을 관리한다.
 * 실제 재고와 발주 기록은 변경하지 않는다.
 */
@Service
@RequiredArgsConstructor
class RecommendationService {

    private final RecommendationSnapshotWriter snapshotWriter;
    private final RecommendationObservations observations;

    /**
     * 추천 근거가 확정된 품목의 권장 발주량을 계산하고 저장한다.
     * 호출자는 점포 소유권과 유효 이용권을 확인한 뒤
     * 추천 산정 트랜잭션 안에서 호출해야 한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public RecommendationResponse calculateAndSave(
            RecommendationRun run,
            RecommendationInputs.Data data,
            RecommendationForecast forecast,
            RecommendationCalendar calendar,
            LocalDate beforeReceiptStart,
            LocalDate leadTimeStart,
            Value coverageConsumption) {

        // 추천 실행 당시 조회한 품목 설정을 사용한다.
        // 별도 설정이 없는 품목은 기존 설정 서비스의 기본값이 적용된다.
        Settings settings = data.settings();

        // 실제 현재고를 기준으로 계산한다.
        // 발주를 등록했더라도 실입고되지 않은 수량은 포함하지 않는다.
        long currentStock = data.balance().getQuantity();

        // 오늘은 실제 소비량과 입력 마감 여부를 반영해 별도로 계산한다.
        Value remainingToday = remainingToday(run, data, forecast);

        // 오늘의 소비량은 위에서 처리했으므로 전체 일별 예측은 내일부터 시작한다.
        // 당일 입고는 시작일과 입고일을 같게 하여 소비 기간을 0일로 유지한다.
        LocalDate fullDayStart = beforeReceiptStart.isBefore(run.expectedReceiptOn())
                ? beforeReceiptStart.plusDays(1)
                : beforeReceiptStart;

        // 입고 전 소비량에만 오늘의 잔여 소비량을 적용한다.
        // 납품 소요 기간과 커버 기간의 예상 소비량은 기존 기준을 유지한다.
        Consumption consumption = Consumption.from(
                forecast,
                settings,
                currentStock,
                run.expectedReceiptOn(),
                fullDayStart,
                leadTimeStart,
                coverageConsumption,
                remainingToday);

        // 동일한 추천 실행 기준일로 다음 달 수요와 권장 발주량을 계산한다.
        // 안전재고, 최소 주문 수량, 발주 단위 및 경고도 함께 반영한다.
        Result result;

        try {
            result = run.calculate(data, forecast, calendar, consumption);
        } catch (RecommendationOrderFormula.QuantityOverflow exception) {

            // 발주량을 임의로 축소하지 않고 산출 불가 사유를 반환한다.
            // 스냅샷 저장 전 종료하므로 잘못된 추천 이력이 남지 않는다.
            return run.unavailable(data,
                    "권장 발주량이 저장 가능한 수량 범위를 초과했습니다.");
        }

        // 계산 당시의 설정과 추천 근거를 스냅샷에 저장한다.
        // 저장이 실패하면 외부 추천 실행 트랜잭션도 함께 롤백된다.
        return snapshotWriter.save(
                data.item(),
                run.calculatedAt(),
                run.expectedReceiptOn(),
                run.targetMonth(),
                result);
    }

    /**
     * 오늘 이미 현재고에 반영된 소비량을 제외하고
     * 입고 전 추가로 소비될 것으로 예상되는 오늘의 잔여 수량을 계산한다.
     */
    private Value remainingToday(
            RecommendationRun run,
            RecommendationInputs.Data data,
            RecommendationForecast forecast) {

        LocalDate today = run.today();

        // 당일 입고는 입고 전 소비 기간이 없으므로 차감하지 않는다.
        if (run.expectedReceiptOn().equals(today)) {
            return Value.of(0);
        }

        long storeId = data.balance().getStore().getId();

        // 오늘의 소비 입력을 마감했다면 추가 소비가 없는 것으로 판단한다.
        if (observations.isClosedToday(storeId, today)) {
            return Value.of(0);
        }

        // 기존 예측 모듈에서 오늘 하루의 전체 예상 소비량을 가져온다.
        Value expected = forecast.dailyDemand(today);

        // 현재고에 이미 반영된 오늘의 최종 유효 소비량을 조회한다.
        // 판매 정정·취소 및 원재료 소비 출고의 기존 집계 기준을 적용한다.
        BigDecimal consumed = observations.consumedToday(
                data.balance(), today);

        // 분수 형태의 계산 정밀도를 유지하면서 실제 소비량을 차감한다.
        Value remaining = expected.add(
                new Value(consumed, BigDecimal.ONE).negate());

        // 오늘 예상량을 초과해 소비했더라도
        // 초과분으로 내일 이후의 예상 소비량을 줄이지 않는다.
        return remaining.numerator().signum() > 0
                ? remaining
                : Value.of(0);
    }
}