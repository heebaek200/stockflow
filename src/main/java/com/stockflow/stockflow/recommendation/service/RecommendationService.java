package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationOrderPlan.Consumption;
import com.stockflow.stockflow.recommendation.service.RecommendationSnapshotWriter.Result;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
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

        // 입고 전 예상 소비량, 입고일 시작 가용재고,
        // 납품 소요 기간 및 유통기한 내 예상 소비량을 계산한다.
        Consumption consumption = Consumption.from(
                forecast,
                settings,
                currentStock,
                run.expectedReceiptOn(),
                beforeReceiptStart,
                leadTimeStart,
                coverageConsumption);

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
}