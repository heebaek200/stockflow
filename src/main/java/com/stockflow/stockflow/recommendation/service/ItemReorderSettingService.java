package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.billing.service.EntitlementService;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.recommendation.entity.ItemReorderSetting;
import com.stockflow.stockflow.recommendation.enums.ForecastBasis;
import com.stockflow.stockflow.recommendation.enums.SafetyStockBasis;
import com.stockflow.stockflow.recommendation.repository.ItemReorderSettingRepository;
import com.stockflow.stockflow.store.service.StoreService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 소유 점포의 활성 품목에 대한 발주 추천 설정을 관리한다. */
@Service
@RequiredArgsConstructor
public class ItemReorderSettingService {
    private final StoreService stores;
    private final ItemRepository items;
    private final ItemReorderSettingRepository settings;
    private final EntitlementService entitlements;
    private final Clock clock;

    /** 저장값을 우선 조회하고 설정 행이 없으면 초기값을 반환한다. */
    @Transactional(readOnly = true)
    public Settings get(AccountPrincipal principal, long storeId, long itemId) {
        stores.get(principal, storeId);
        Item item = items.findByStore_IdAndIdAndDeletedAtIsNull(storeId, itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        return getForItem(item);
    }

    /** 소유 점포와 활성 여부를 확인한 품목의 추천 설정을 반환한다. */
    Settings getForItem(Item item) {
        // 점주가 직접 저장한 품목별 설정을 우선 사용한다.
        return settings.findByItem_Id(item.getId())
                .map(Settings::from)
                // 별도 설정이 없으면 설정 조회와 추천 산정에 동일한 중기 보관 기본값을 적용한다.
                .orElseGet(ItemReorderSettingService::initialSettings);
    }

    /** 첫 결제 전이거나 유효 이용권이 있는 소유 점주의 설정을 저장한다. */
    @Transactional
    public Settings save(AccountPrincipal principal, long storeId, long itemId, Settings values) {
        stores.get(principal, storeId);

        // 품목을 먼저 잠가 첫 저장이 동시에 요청돼도 설정 행을 한 건만 생성한다.
        Item item = items.findLockedByStore_IdAndId(storeId, itemId)
                .filter(candidate -> candidate.getDeletedAt() == null)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        long ownerId = principal.accountId();
        if (entitlements.hasEntitlementHistory(ownerId)
                && !entitlements.hasActiveUnrefundedEntitlement(ownerId, nowUtc)) {
            throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
        }

        // 품목을 잠근 뒤 설정 행도 잠금 조회해 다른 요청이 먼저 커밋한 설정을 확인한다.
        ItemReorderSetting setting = settings.findLockedByItem_Id(itemId)
                .orElseGet(() -> ItemReorderSetting.forItem(item));
        setting.update(values.lookbackDays(), values.coverageDays(), values.leadTimeDays(),
                values.shelfLifeDays(), values.forecastBasis(), values.safetyStockBasis(),
                values.safetyStockRate(), values.minimumOrderQuantity(), values.orderMultiple());
        return Settings.from(settings.save(setting));
    }

    /** 미설정 품목에 적용할 공통 초기값 제안이다. 조회만으로 설정 행을 저장하지 않는다. */
    private static Settings initialSettings() {
        return new Settings((short) 28, (short) 7, null, null, ForecastBasis.DAILY_AVERAGE,
                SafetyStockBasis.DAILY_CONSUMPTION_PERCENT, new BigDecimal("0.40"), 1, 1);
    }

    /** 검증을 마친 설정값과 조회 결과를 나타낸다. */
    public record Settings(short lookbackDays, short coverageDays, Short leadTimeDays, Short shelfLifeDays,
                           ForecastBasis forecastBasis, SafetyStockBasis safetyStockBasis,
                           BigDecimal safetyStockRate, long minimumOrderQuantity, long orderMultiple) {

        private static Settings from(ItemReorderSetting setting) {
            return new Settings(setting.getLookbackDays(), setting.getCoverageDays(), setting.getLeadTimeDays(),
                    setting.getShelfLifeDays(), setting.getForecastBasis(), setting.getSafetyStockBasis(),
                    setting.getSafetyStockRate(), setting.getMinimumOrderQuantity(), setting.getOrderMultiple());
        }
    }
}