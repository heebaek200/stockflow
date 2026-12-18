package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockBalance;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockBalanceRepository;
import com.stockflow.stockflow.inventory.repository.StockReceiptLineRepository;
import com.stockflow.stockflow.recommendation.entity.StoreSeason;
import com.stockflow.stockflow.recommendation.repository.StoreSeasonRepository;
import com.stockflow.stockflow.recommendation.service.ItemReorderSettingService.Settings;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.NavigableMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 발주 추천 산정에 필요한 점포·품목·현재고·소비 표본을 조회한다. */
@Component
@RequiredArgsConstructor
class RecommendationInputs {

    private final StoreAuthorization authorization;
    private final ItemRepository items;
    private final StockBalanceRepository balances;
    private final StockReceiptLineRepository receiptLines;
    private final ItemReorderSettingService reorderSettings;
    private final StoreSeasonRepository seasons;
    private final RecommendationObservations observations;

    /**
     * 추천 산정에 사용할 데이터를 동일한 업무 트랜잭션에서 조회한다.
     * 추천 실행 서비스가 트랜잭션과 한국 업무일을 결정한 뒤 호출한다.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Data load(AccountPrincipal principal, long storeId,
                     long itemId, LocalDate today) {

        // 추천 수량 산출은 점주 전용이므로 소속 점원도 접근할 수 없다.
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        // 기존 공통 권한 검사를 재사용해 점포 소유 여부와 유효 이용권을 확인한다.
        authorization.require(principal, storeId,
                StoreAuthorization.Permission.STORE_WRITE);

        // 다른 점포의 품목이나 논리 삭제된 품목은 추천 대상에서 제외한다.
        Item item = items.findByStore_IdAndIdAndDeletedAtIsNull(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 추천 산정 시점의 현재고 수량과 재고 버전을 조회한다.
        StockBalance balance = balances.findByStore_IdAndItem_Id(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 저장된 추천 설정이 없으면 기존 설정 서비스의 공통 기본값을 사용한다.
        Settings settings = reorderSettings.getForItem(item);

        // 전체 취소된 입고를 제외하고 원본 입고 ID별로 한 번씩 집계한다.
        // 수량 정정은 횟수를 유지하며 출처 판정과 응답·스냅샷에 같은 값을 사용한다.
        long receiptCount = receiptLines.countOriginalReceipts(storeId, itemId);

        // 설정된 참조 기간 안에서 어제까지의 유효 소비량과 마감된 0일을 조회한다.
        NavigableMap<LocalDate, BigDecimal> consumption =
                observations.load(balance, today, settings.lookbackDays());

        // 현재 점포에 등록된 시즌만 조회하여 이후 날짜별 수요 계산에 사용한다.
        List<StoreSeason> storeSeasons =
                seasons.findByStore_IdOrderByIdAsc(storeId);

        return new Data(item, balance, settings, receiptCount,
                consumption, List.copyOf(storeSeasons));
    }

    /** 한 번의 추천 산정에서 공통으로 사용할 조회 결과를 보관한다. */
    record Data(
            Item item,
            StockBalance balance,
            Settings settings,
            long receiptCount,
            NavigableMap<LocalDate, BigDecimal> consumption,
            List<StoreSeason> seasons
    ) {

        /** 실입고 10회 이상과 관측 7일 이상을 모두 충족하는지 확인한다. */
        boolean hasStoreHistory() {
            return RecommendationOrderFormula.useStoreHistory(
                    receiptCount, consumption.size());
        }
    }
}