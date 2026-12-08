package com.stockflow.stockflow.recommendation.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.service.EntitlementService;
import com.stockflow.stockflow.recommendation.entity.StoreSeason;
import com.stockflow.stockflow.recommendation.repository.StoreSeasonRepository;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import com.stockflow.stockflow.store.service.StoreService;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.MonthDay;
import java.time.ZoneOffset;
import java.util.BitSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포 시즌의 조회와 전체 교체를 처리한다. */
@Service
@RequiredArgsConstructor
public class StoreSeasonService {

    private static final int REFERENCE_YEAR = 2000;
    private static final int DAYS_IN_REFERENCE_YEAR = 366;

    private final StoreService storeService;
    private final StoreRepository stores;
    private final StoreSeasonRepository seasons;
    private final EntitlementService entitlements;
    private final Clock clock;

    /** 소유 점포에 저장된 시즌 목록을 조회한다. */
    @Transactional(readOnly = true)
    public SeasonList get(AccountPrincipal principal, long storeId) {
        storeService.get(principal, storeId);
        return SeasonList.from(seasons.findByStore_IdOrderByIdAsc(storeId));
    }

    /** 유효 이용권이 있는 소유 점주의 시즌 목록을 한 트랜잭션에서 교체한다. */
    @Transactional
    public SeasonList replace(AccountPrincipal principal, long storeId, List<SeasonDraft> drafts) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }

        // 같은 점포에 전체 교체 요청이 동시에 들어와도 두 목록이 섞이지 않도록 직렬화한다.
        Store store = stores.findLockedByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (!entitlements.hasActiveUnrefundedEntitlement(principal.accountId(), nowUtc)) {
            throw new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED);
        }

        validateNoOverlap(drafts);

        // 새 목록 검증이 끝난 뒤 기존 행을 삭제한다. 저장 실패 시 삭제도 함께 롤백된다.
        seasons.deleteAllForStore(storeId);
        List<StoreSeason> replacements = drafts.stream()
                .map(draft -> StoreSeason.create(store, draft.name(),
                        draft.start().getMonthValue(), draft.start().getDayOfMonth(),
                        draft.end().getMonthValue(), draft.end().getDayOfMonth()))
                .toList();
        return SeasonList.from(seasons.saveAll(replacements));
    }

    /** 시작일과 종료일을 포함해 계절 구간을 비교한다. */
    private static void validateNoOverlap(List<SeasonDraft> drafts) {
        BitSet occupied = new BitSet(DAYS_IN_REFERENCE_YEAR + 1);
        for (int index = 0; index < drafts.size(); index++) {
            SeasonDraft draft = drafts.get(index);
            int start = draft.start().atYear(REFERENCE_YEAR).getDayOfYear();
            int end = draft.end().atYear(REFERENCE_YEAR).getDayOfYear();

            // 12월 31일 다음은 1월 1일로 이어서 연말을 넘는 시즌도 검사한다.
            for (int day = start; ; day = day % DAYS_IN_REFERENCE_YEAR + 1) {
                if (occupied.get(day)) {
                    throw new InvalidFieldException("seasons[" + index + "]",
                            FieldErrorCode.INVALID_VALUE, "다른 시즌과 날짜가 겹칩니다.");
                }
                occupied.set(day);
                if (day == end) {
                    break;
                }
            }
        }
    }

    /** 실제 달력에서 유효한 시작·종료 월일로 구성한 시즌 입력이다. */
    public record SeasonDraft(String name, MonthDay start, MonthDay end) {}

    /** 시즌 API가 반환하는 목록이다. */
    public record SeasonList(List<SeasonView> seasons) {
        private static SeasonList from(List<StoreSeason> seasons) {
            return new SeasonList(seasons.stream().map(season -> new SeasonView(
                    season.getName(), season.getStartMonth(), season.getStartDay(),
                    season.getEndMonth(), season.getEndDay())).toList());
        }
    }

    /** 시즌 설정 화면에 공개하는 이름과 시작·종료 월일이다. */
    public record SeasonView(String name, int startMonth, int startDay, int endMonth, int endDay) {}
}