package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.recommendation.dto.RecommendationRequest;
import com.stockflow.stockflow.recommendation.dto.RecommendationResponse;
import com.stockflow.stockflow.recommendation.entity.AreaUsageReference;
import java.util.Optional;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.MultipleReferences;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.Selected;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.Selection;
import com.stockflow.stockflow.recommendation.service.RecommendationForecastSelector.Unavailable;
import com.stockflow.stockflow.recommendation.service.TurnoverFormula.Value;
import org.springframework.context.annotation.PropertySource;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.transaction.annotation.Transactional;

/**
 * 발주 추천의 전체 실행 과정을 관리한다.
 * 권한 검사부터 추천 근거 조회, 수량 계산과 스냅샷 저장까지
 * 하나의 트랜잭션에서 처리한다.
 */
// 공개 캘린더에서 확보한 한국 공휴일을 기본 설정으로 불러온다.
@PropertySource("classpath:recommendation/kr-holidays-2025-2027.properties")
@EnableConfigurationProperties(RecommendationSettings.class)
@Service
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
public class RecommendationExecutionService {

    private final Clock clock;
    private final RecommendationInputs inputs;
    private final RecommendationForecastSelector selector;
    private final RecommendationService recommendations;

    private final RecommendationSettings configuration;

    /**
     * 컨트롤러에서 호출하는 추천 실행 진입점이다.
     * 계산 기준과 상권 대응 정보는 서버 설정으로 결정한다.
     */
    @Transactional
    public RecommendationResponse recommend(
            AccountPrincipal principal,
            long storeId,
            RecommendationRequest request) {

        // 요청별로 독립적인 산정 기준을 생성한다.
        // 다른 점포나 동시 요청의 설정이 섞이지 않도록 한다.
        Rules rules = new RecommendationRules(
                configuration,
                storeId,
                request.itemId());

        // 기존 추천 실행 로직을 동일한 트랜잭션 안에서 재사용한다.
        return recommend(principal, storeId, request, rules);
    }

    /**
     * 점주가 요청한 품목의 발주 추천을 실행한다.
     * 산정 근거가 부족하면 수량과 스냅샷 없이 사유를 반환한다.
     * 산정 기준은 서버 내부에서 제공하며 요청 본문으로 받지 않는다.
     */
    @Transactional
    public RecommendationResponse recommend(
            AccountPrincipal principal,
            long storeId,
            RecommendationRequest request,
            Rules rules) {

        // 서버 시계를 한 번만 읽어 추천 실행 시각을 확정한다.
        // 계산 중 자정이나 월말이 지나더라도 같은 업무일을 사용한다.
        RecommendationRun run = RecommendationRun.start(
                clock, request.expectedReceiptOn());

        // 점주 권한, 점포 소유권, 유효 이용권을 검사한다.
        // 해당 점포의 활성 품목과 현재고, 설정, 소비 이력을 조회한다.
        RecommendationInputs.Data data = inputs.load(
                principal,
                storeId,
                request.itemId(),
                run.today());

        // 한국 업무일 기준 오늘 입고는 허용하고 과거 입고는 산정 전에 거절한다.
        if (run.expectedReceiptOn().isBefore(run.today())) {
            throw new InvalidFieldException(
                    "expectedReceiptOn", FieldErrorCode.OUT_OF_RANGE,
                    "예정 입고일은 오늘 또는 이후 날짜를 입력해 주세요.");
        }

        // 기존 품목별 추천 설정을 사용한다.
        // 미설정 품목에는 설정 서비스의 공통 기본값이 적용된다.
        Settings settings = data.settings();

        // 공휴일 자료가 부족하면 수량 계산과 스냅샷 저장을 건너뛴다.
        if (configuration.publicHolidays().isEmpty()
                || !RecommendationCalendar.covers(run, data)) {
            return run.unavailable(data, "추천 계산 기간의 공휴일 자료가 부족합니다.");
        }

        // 한국 공휴일과 해당 점포의 시즌 설정을 결합한다.
        // 날짜 유형과 시즌 분류에는 동일한 달력을 사용한다.
        RecommendationCalendar calendar = new RecommendationCalendar(
                rules.publicHolidays(
                        run.today(),
                        run.expectedReceiptOn(),
                        settings),
                data.seasons());

        // 매장 이력이 충분하면 상권 품목 대응 정보를 조회하지 않는다.
        // 부족한 경우에만 서버가 관리하는 비교 품목 키를 사용한다.
        String itemKey = data.hasStoreHistory()
                ? null
                : rules.itemKey(storeId, request.itemId());

        // 매장 이력 또는 비교 가능한 상권 참고량을 선택한다.
        // 월별 소비량은 월평균 설정을 사용하는 경우에만 계산한다.
        Selection selection = selector.select(
                data,
                itemKey,
                date -> calendar.pattern(date).orElse(null),
                () -> RecommendationDailyDemand.groupByMonth(
                        data.consumption()),
                data.hasStoreHistory()
                        ? Optional.empty()
                        : rules.configuredReferenceId());

        // 매장 이력과 상권 자료가 모두 부족하면 산출 불가로 처리한다.
        // 발주량 0과 산출 불가는 서로 다른 결과다.
        if (selection instanceof Unavailable unavailable) {
            return run.unavailable(data, unavailable.reason());
        }

        // 추천 근거가 확정된 경우 해당 자료로 예상 소모량을 계산한다.
        RecommendationForecast forecast;

        if (selection instanceof Selected selected) {
            forecast = selected.forecast();
        } else if (selection instanceof MultipleReferences multiple) {

            // 지정한 상권 자료의 검증과 예측 객체 생성을 위임한다.
            forecast = multiple.resolve(
                    rules.selectReference(multiple.candidates()));
        } else {
            throw new IllegalStateException(
                    "지원하지 않는 추천 근거입니다.");
        }

        // 입고 전 예상 소비 기간과 안전재고 산정 기준을 준비한다.
        // 날짜별 예상 소비량은 앞에서 선정한 동일한 근거를 사용한다.
        CalculationBasis basis = rules.calculationBasis(
                run.today(),
                run.expectedReceiptOn(),
                settings,
                forecast::dailyDemand);

        // 예상 가용재고, 안전재고, 발주 단위와 경고를 계산한다.
        // 계산 결과와 당시 산정 근거를 동일한 트랜잭션으로 저장한다.
        return recommendations.calculateAndSave(
                run,
                data,
                forecast,
                calendar,
                basis.beforeReceiptStart(),
                basis.leadTimeStart(),
                basis.coverageConsumption());
    }

    /**
     * 추천 실행에 필요한 서버 내부 산정 기준이다.
     * 클라이언트가 상권 자료나 계산 기준을 임의로 지정할 수 없다.
     */
    public interface Rules {

        // 관측 기간과 예상 소비 기간에 필요한 한국 공휴일을 제공한다.
        Set<LocalDate> publicHolidays(
                LocalDate today,
                LocalDate expectedReceiptOn,
                Settings settings);

        // 점포와 품목에 대응하는 상권 비교 키를 반환한다.
        // 대응 관계가 없으면 null을 반환한다.
        String itemKey(long storeId, long itemId);

        // 지정된 상권 자료가 없는 기존 호출도 지원한다.
        default Optional<Long> configuredReferenceId() {
            return Optional.empty();
        }

        // 비교 조건을 통과한 여러 상권 자료 중 사용할 자료를 선정한다.
        long selectReference(List<AreaUsageReference> candidates);

        // 입고 전 소비 기간과 안전재고 계산에 사용할 기준을 결정한다.
        CalculationBasis calculationBasis(
                LocalDate today,
                LocalDate expectedReceiptOn,
                Settings settings,
                Function<LocalDate, Value> dailyDemand);
    }

    /** 입고 전 소비량과 안전재고를 계산하는 데 필요한 기준값이다. */
    public record CalculationBasis(
            LocalDate beforeReceiptStart,
            LocalDate leadTimeStart,
            Value coverageConsumption
    ) {}
}