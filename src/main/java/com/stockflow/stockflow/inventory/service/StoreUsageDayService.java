package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.service.EntitlementService;
import com.stockflow.stockflow.inventory.entity.StoreUsageDay;
import com.stockflow.stockflow.inventory.repository.StoreUsageDayRepository;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import com.stockflow.stockflow.store.service.StoreService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포별 판매·소비 입력 마감 상태를 관리한다. */
@Service
@RequiredArgsConstructor
public class StoreUsageDayService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final StoreService storeService;
    private final StoreRepository stores;
    private final StoreUsageDayRepository usageDays;
    private final EntitlementService entitlements;
    private final Clock clock;

    /** 소유 점포의 업무일 마감 상태를 조회한다. 마감 기록이 없으면 미마감이다. */
    @Transactional(readOnly = true)
    public Closure get(AccountPrincipal principal, long storeId, LocalDate businessDate) {
        Store store = storeService.get(principal, storeId);
        validateBusinessDate(store, businessDate, clock.instant());

        return usageDays.findByStore_IdAndBusinessDate(storeId, businessDate)
                .map(day -> Closure.from(businessDate, day.getClosedAt()))
                .orElseGet(() -> Closure.from(businessDate, null));
    }

    /** 유효 이용권이 있는 소유 점주의 업무일 마감 상태를 변경한다. */
    @Transactional
    public Closure save(AccountPrincipal principal, long storeId, LocalDate businessDate, boolean closed) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        // 첫 마감 두 건이 동시에 들어와도 같은 점포의 마감 행을 중복 생성하지 않도록 직렬화한다.
        Store store = stores.findLockedByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        if (!entitlements.hasActiveUnrefundedEntitlement(principal.accountId(), nowUtc)) {
            throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
        }
        validateBusinessDate(store, businessDate, now);

        StoreUsageDay day = usageDays.findByStore_IdAndBusinessDate(storeId, businessDate).orElse(null);
        if (day == null) {
            // 기록이 없는 상태에서 미마감으로 저장하면 상태 변경이 없다.
            if (!closed) {
                return Closure.from(businessDate, null);
            }
            day = usageDays.save(StoreUsageDay.close(store, businessDate, nowUtc));
        } else {
            day.changeClosure(closed, nowUtc);
        }
        return Closure.from(businessDate, day.getClosedAt());
    }

    /** UTC로 저장된 점포 등록 시각과 현재 시각을 모두 한국 업무일로 환산한다. */
    private static void validateBusinessDate(Store store, LocalDate businessDate, Instant now) {
        LocalDate registrationDate = store.getCreatedAt().toInstant(ZoneOffset.UTC)
                .atZone(BUSINESS_ZONE).toLocalDate();
        LocalDate today = now.atZone(BUSINESS_ZONE).toLocalDate();
        if (businessDate.isBefore(registrationDate) || businessDate.isAfter(today)) {
            throw new InvalidFieldException("businessDate", FieldErrorCode.OUT_OF_RANGE,
                    "점포 등록일부터 오늘까지의 업무일을 입력해 주세요.");
        }
    }

    /** API에 반환할 업무일과 마감 시각이다. */
    public record Closure(LocalDate businessDate, boolean closed, OffsetDateTime closedAt) {
        private static Closure from(LocalDate businessDate, LocalDateTime closedAt) {
            OffsetDateTime timestamp = closedAt == null ? null : closedAt.atOffset(ZoneOffset.UTC);
            return new Closure(businessDate, timestamp != null, timestamp);
        }
    }
}