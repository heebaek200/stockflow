package com.stockflow.stockflow.recommendation.service;


import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.recommendation.dto.RecommendationHistoryResponse;
import com.stockflow.stockflow.recommendation.dto.RecommendationHistoryResponse.Choice;
import com.stockflow.stockflow.recommendation.dto.RecommendationHistoryResponse.Choices;
import com.stockflow.stockflow.recommendation.dto.RecommendationHistoryResponse.Entry;
import com.stockflow.stockflow.recommendation.entity.RecommendationSnapshot;
import com.stockflow.stockflow.recommendation.repository.RecommendationSnapshotRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 점주가 소유한 점포의 추천 이력 목록과 상세를 조회한다.
 * 저장된 스냅샷을 사용하며 추천 재계산과 AI 호출은 수행하지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationHistoryService {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    // MySQL 날짜 타입에서 지원하는 연도 범위
    private static final int MIN_YEAR = 1000;
    private static final int MAX_YEAR = 9999;

    private final RecommendationReadAccess readAccess;
    private final ItemRepository items;
    private final RecommendationSnapshotRepository snapshots;
    private final RecommendationSnapshotReader reader;

    /** 조회 목적에 따라 삭제 품목의 포함 기준을 구분한다. */
    public Choices choices(
            AccountPrincipal principal, long storeId, boolean trend, String keyword, PaginationRequest pagination) {
        long ownerId = readAccess.requireOwner(principal, storeId);
        Page<Item> page = snapshots.findHistoryItems(ownerId, storeId, trend, keyword, pagination.toPageRequest());
        return new Choices(page.stream().map(Choice::from).toList(),
                pagination.page(), pagination.size(), page.getTotalElements());
    }

    /** 기간과 품목 조건에 해당하는 추천 이력을 페이지 단위로 조회한다. */
    public RecommendationHistoryResponse list(
            AccountPrincipal principal,
            long storeId,
            LocalDate fromDate,
            LocalDate toDate,
            Long itemId,
            PaginationRequest pagination) {

        // 점주 역할과 점포 소유권을 확인한다.
        long ownerId = readAccess.requireOwner(principal, storeId);

        // 시작일과 종료일이 모두 입력된 경우 날짜 순서를 검사한다.
        if (fromDate != null && toDate != null
                && fromDate.isAfter(toDate)) {
            throw new InvalidFieldException(
                    "toDate",
                    FieldErrorCode.INVALID_VALUE,
                    "종료일은 시작일보다 빠를 수 없습니다.");
        }

        // 품목 필터가 지정되면 해당 점포의 품목인지 먼저 확인한다.
        // 논리 삭제된 품목도 과거 추천 이력 조회를 허용한다.
        if (itemId != null) {
            items.findByStore_IdAndId(storeId, itemId)
                    .orElseThrow(() ->
                            new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        }

        // 시작일은 당일 한국 자정부터 조회한다.
        LocalDateTime fromAt = dayStartUtc(
                fromDate, "fromDate", false);

        // 종료일은 다음 날 한국 자정 미만까지 조회한다.
        LocalDateTime toAt = dayStartUtc(
                toDate, "toDate", true);

        // 점주·점포·품목·산정 기간을 함께 적용해 추천 이력을 조회한다.
        Page<RecommendationSnapshot> result = snapshots.findHistory(
                ownerId,
                storeId,
                itemId,
                fromAt,
                toAt,
                pagination.toPageRequest());

        // 저장 당시의 계산 근거와 AI 설명을 그대로 복원한다.
        List<Entry> history = result.getContent()
                .stream()
                .map(this::entry)
                .toList();

        // 조회 결과가 없는 페이지도 전체 검색 건수는 유지한다.
        return new RecommendationHistoryResponse(
                history,
                pagination.page(),
                pagination.size(),
                result.getTotalElements());
    }

    /** 현재 점주가 소유한 점포의 추천 상세 한 건을 조회한다. */
    public Entry detail(
            AccountPrincipal principal,
            long storeId,
            long recommendationId) {

        // 이용권 만료 이후에도 소유 점주의 기존 이력 조회를 허용한다.
        long ownerId = readAccess.requireOwner(principal, storeId);

        // 다른 점포의 추천 ID이거나 존재하지 않는 경우 404를 반환한다.
        RecommendationSnapshot snapshot = snapshots.findHistoryDetail(
                        ownerId,
                        storeId,
                        recommendationId)
                .orElseThrow(() ->
                        new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        // 현재 설정과 재고를 참조하지 않고 저장된 결과만 반환한다.
        return entry(snapshot);
    }

    /** 품목은 목록·상세 쿼리에 함께 로드하여 건별 조회를 방지한다. */
    private Entry entry(RecommendationSnapshot snapshot) {
        return Entry.of(reader.read(snapshot), snapshot.getItem());
    }

    /**
     * 한국 업무일을 DB 조회용 UTC 시각으로 변환한다.
     * 입력 날짜와 UTC 변환 결과 모두 MySQL 지원 범위를 검사한다.
     */
    private LocalDateTime dayStartUtc(
            LocalDate date,
            String field,
            boolean exclusiveEnd) {

        // 날짜 조건을 생략하면 해당 방향의 조회 범위를 제한하지 않는다.
        if (date == null) {
            return null;
        }

        // 사용자가 입력한 원본 날짜의 연도를 먼저 검사한다.
        validateYear(date.getYear(), field);

        // 종료일은 다음 날 자정 미만으로 조회하여 당일 전체를 포함한다.
        LocalDate boundary = exclusiveEnd ? date.plusDays(1) : date;

        // 한국 업무일의 자정을 DB 저장 기준인 UTC로 변환한다.
        LocalDateTime utc = boundary.atStartOfDay(KOREA)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();

        // 시차로 인해 UTC 변환 후 지원 범위를 벗어나는 경우도 거절한다.
        validateYear(utc.getYear(), field);

        return utc;
    }

    /** MySQL DATE 및 DATETIME에서 지원하는 연도 범위를 검사한다. */
    private static void validateYear(int year, String field) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw new InvalidFieldException(
                    field,
                    FieldErrorCode.OUT_OF_RANGE,
                    "1000년부터 9999년까지 조회할 수 있습니다.");
        }
    }
}
