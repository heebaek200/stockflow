package com.stockflow.stockflow.inventory.service;


import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.account.enums.ActorType;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.inventory.dto.InventoryResponse;
import com.stockflow.stockflow.inventory.dto.StockReceiptRequest;
import com.stockflow.stockflow.inventory.dto.StockReceiptResponse;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.entity.StockMovement;
import com.stockflow.stockflow.inventory.entity.StockReceipt;
import com.stockflow.stockflow.inventory.entity.StockReceiptLine;
import com.stockflow.stockflow.inventory.entity.StockReceiptAttempt.Key;
import com.stockflow.stockflow.inventory.enums.MovementType;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.inventory.repository.StockReceiptAttemptRepository;
import com.stockflow.stockflow.inventory.repository.StockReceiptAttemptRepository.StoredAttempt;
import com.stockflow.stockflow.inventory.repository.StockReceiptLineRepository;
import com.stockflow.stockflow.inventory.repository.StockReceiptRepository;
import com.stockflow.stockflow.store.entity.Store;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** 점포별 실입고 등록과 이력 조회를 처리한다. */
@Service
@RequiredArgsConstructor
public class StockReceiptService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    private final StoreAuthorization authorization;
    private final StockReceiptRepository receipts;
    private final StockReceiptLineRepository receiptLines;
    private final ItemRepository items;
    private final StockChangeService changes;
    private final EntityManager entityManager;
    private final StockReceiptAttemptRepository attempts;
    private final ObjectMapper json;

    /**
     * 실제 입고 한 건을 등록하고, 반영 직후 품목별 현재고와 버전을 반환한다.
     *
     * 요청 배열의 중복 품목을 검사한 뒤 품목 ID 오름차순으로 처리한다.
     * 각 품목의 쓰기 잠금과 활성 상태를 확인하고 상세를 저장한 뒤,
     * 공통 재고 변경 서비스에서 현재고와 RECEIPT 변동 이력을 반영한다.
     *
     * 처리 도중 한 품목이라도 실패하면 헤더, 상세, 앞서 반영한 현재고와
     * 변동 이력이 모두 롤백된다. 성공 응답의 품목 순서는 원래 요청 순서를 따른다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StockReceiptResponse.Created create(AccountPrincipal principal, long storeId, String requestKey,
                                               StockReceiptRequest.Create request) {
        // 입고 데이터를 저장하기 전에 현재 점포 범위와 유효 이용권을 공통 인가로 확인한다.
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_WRITE);

        Instant receivedAt = request.receivedAt().truncatedTo(ChronoUnit.MICROS);
        Key attemptKey = requestKey == null ? null
                : new Key(storeId, principal.role().name(), principal.accountId(), requestKey);
        if (attemptKey != null) {
            byte[] hash = requestHash(receivedAt, request.items());
            StoredAttempt prior = attempts.lock(attemptKey, hash);
            if (!MessageDigest.isEqual(hash, prior.requestHash())) {
                throw new BusinessException(ErrorCode.CONFLICT);
            }
            if (prior.responseBody() != null) {
                return json.readValue(prior.responseBody(), StockReceiptResponse.Created.class);
            }
        }

        Set<Long> seenItemIds = new HashSet<>();
        for (StockReceiptRequest.Line input : request.items()) {
            // 정렬 전에 검사해 중복 품목의 원래 요청 위치를 오류에 담는다.
            if (!seenItemIds.add(input.itemId())) {
                throw new InvalidFieldException(input.itemField(), FieldErrorCode.INVALID_VALUE,
                        "같은 품목을 한 번만 입력해 주세요.");
            }
        }

        // 로그인 역할에 따라 작업자를 정하고, 헤더에는 해당 역할의 작업자 FK 하나만 채운다.
        ActorType actorType = switch (principal.role()) {
            case OWNER -> ActorType.OWNER;
            case STAFF -> ActorType.STAFF;
        };
        Owner owner = actorType == ActorType.OWNER
                ? entityManager.getReference(Owner.class, principal.accountId()) : null;
        Staff staff = actorType == ActorType.STAFF
                ? entityManager.getReference(Staff.class, principal.accountId()) : null;

        // 헤더와 변동 이력이 DATETIME(6)의 같은 시각을 기록하도록 정밀도를 맞춘다.
        // 이번 요청의 모든 상세를 같은 헤더에 연결한다. 이후 품목 처리에 실패하면 이 헤더도 함께 롤백된다.
        StockReceipt receipt = receipts.save(StockReceipt.record(
                entityManager.getReference(Store.class, storeId),
                LocalDateTime.ofInstant(receivedAt, ZoneOffset.UTC), actorType, owner, staff));

        // 모든 요청이 품목 ID 오름차순으로 잠금을 얻어, 같은 두 품목을 역순으로 잠그는 상황을 피한다.
        List<StockReceiptRequest.Line> orderedInputs = request.items().stream()
                .sorted(Comparator.comparingLong(StockReceiptRequest.Line::itemId))
                .toList();
        InventoryResponse.Stock[] stocks = new InventoryResponse.Stock[orderedInputs.size()];

        for (StockReceiptRequest.Line input : orderedInputs) {
            // 상세를 먼저 INSERT하면 외래키 검사가 품목 행의 공유 잠금을 잡을 수 있다.
            boolean active = items.findLockedDeletionFlag(storeId, input.itemId()).orElse(1) == 0;
            if (!active) {
                throw new InvalidFieldException(input.itemField(), FieldErrorCode.INVALID_VALUE,
                        "이 점포의 활성 품목을 선택해 주세요.");
            }

            Item item = entityManager.getReference(Item.class, input.itemId());
            StockReceiptLine line = receiptLines.save(StockReceiptLine.record(receipt, item, input.quantity()));
            // 변동 이력의 receipt_line_id에 원본 상세를 연결해, 어떤 입고가 재고를 늘렸는지 추적할 수 있게 한다.
            StockMovement.Source source = new StockMovement.Source(line, null, null, null, null, null);
            StockMovement movement;
            try {
                // 공통 서비스가 현재고를 갱신하고 원본 입고 상세를 변동 이력에 연결한다.
                movement = changes.apply(principal, storeId, input.itemId(), MovementType.RECEIPT,
                        input.quantity(), receivedAt, source);
            } catch (InvalidFieldException exception) {
                ApiResponse.FieldError error = exception.error();
                if (!"quantity".equals(error.field())) {
                    throw exception;
                }
                // 공통 서비스의 수량 오류를 실입고 요청의 배열 경로로 반환한다.
                throw new InvalidFieldException("items[" + input.index() + "].quantity",
                        error.code(), error.message());
            }

            // 현재고 응답은 잠금 순서와 별개로 원래 요청 순서를 유지한다.
            stocks[input.index()] = InventoryResponse.Stock.from(movement.getStockBalance());
        }
        StockReceiptResponse.Created created = new StockReceiptResponse.Created(receipt.getId(), List.of(stocks));
        if (attemptKey != null) {
            attempts.complete(attemptKey, created.id(), json.writeValueAsString(created));
        }
        return created;
    }

    /** 저장 정밀도의 시각과 요청 순서의 정수 값으로 본문 비교값을 만든다. */
    private static byte[] requestHash(Instant receivedAt, List<StockReceiptRequest.Line> lines) {
        StringBuilder canonical = new StringBuilder(receivedAt.toString());
        for (StockReceiptRequest.Line line : lines) {
            canonical.append('|').append(line.itemId()).append(':').append(line.quantity());
        }
        try {
            return MessageDigest.getInstance("SHA-256").digest(canonical.toString().getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("실입고 요청 비교값을 생성하지 못했습니다.", exception);
        }
    }

    /** 한국 업무일과 품목으로 필터링한 입고 목록을 조회한다. */
    @Transactional(readOnly = true)
    public StockReceiptResponse.History list(AccountPrincipal principal, long storeId,
                                             LocalDate fromDate, LocalDate toDate, Long itemId,
                                             PaginationRequest pagination) {
        // 소유 점주는 자기 점포 이력을 조회할 수 있고, 점원은 활성 배정과 유효한 이용권이 필요하다.
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_READ);
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new InvalidFieldException("toDate", FieldErrorCode.INVALID_VALUE,
                    "종료일은 시작일과 같거나 이후여야 합니다.");
        }

        LocalDateTime fromUtc = fromDate == null ? null : dayStartUtc(fromDate);
        // 종료일 다음 날 00:00 미만으로 조회해 종료일 전체를 포함한다.
        LocalDateTime toUtc = toDate == null ? null : dayStartUtc(toDate.plusDays(1));
        Page<StockReceipt> result = receipts.findHistory(storeId, fromUtc, toUtc, itemId, pagination.toPageRequest());
        // 현재 페이지가 비어 있어도 totalElements는 조건에 맞는 전체 입고 건수를 반환한다.
        return new StockReceiptResponse.History(toDetails(result.getContent()),
                pagination.page(), pagination.size(), result.getTotalElements());
    }

    /** 지정한 점포에 속하는 입고 한 건의 상세를 조회한다. */
    @Transactional(readOnly = true)
    public StockReceiptResponse.Detail get(AccountPrincipal principal, long storeId, long receiptId) {
        authorization.require(principal, storeId, StoreAuthorization.Permission.STORE_READ);
        // 입고 ID가 존재하더라도 요청한 점포 소속이 아니면 조회 결과를 반환하지 않는다.
        StockReceipt receipt = receipts.findByStore_IdAndId(storeId, receiptId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return toDetails(List.of(receipt)).getFirst();
    }

    /** 선택된 입고의 전체 상세와 유효 수량을 한 번에 조립한다. */
    private List<StockReceiptResponse.Detail> toDetails(List<StockReceipt> headers) {
        // 빈 페이지에서는 상세나 정정 이력을 조회할 대상이 없다.
        if (headers.isEmpty()) {
            return List.of();
        }

        // 페이지에 들어온 헤더 ID로 상세를 일괄 조회한다. 품목 필터에 걸린 입고도 소속 상세를 모두 반환한다.
        List<Long> receiptIds = headers.stream().map(StockReceipt::getId).toList();
        List<StockReceiptLine> lines = receiptLines.findByStockReceipt_IdInOrderByIdAsc(receiptIds);
        Map<Long, Long> effectiveQuantities = new HashMap<>();
        Set<Long> cancelledReceipts = new HashSet<>();

        if (!lines.isEmpty()) {
            List<Long> lineIds = lines.stream().map(StockReceiptLine::getId).toList();
            List<StockMovement> revisions = receiptLines.findRevisions(lineIds, MovementType.RECEIPT,
                    List.of(MovementType.CORRECTION, MovementType.CANCELLATION));
            for (StockMovement revision : revisions) {
                // 정정·취소 행에서 원본 입고 변동을 거쳐 해당 입고 상세를 찾는다.
                StockReceiptLine originalLine = revision.getRevisesMovement().getReceiptLine();
                // 첫 변경은 최초 수량에서 시작하고, 이후 변경은 직전 유효 수량에 증감량을 더한다.
                long previous = effectiveQuantities.getOrDefault(
                        originalLine.getId(), originalLine.getQuantity());
                long effective = Math.addExact(previous, revision.getQuantityDelta());
                effectiveQuantities.put(originalLine.getId(), effective);

                // 입고 취소는 헤더 전체를 대상으로 하므로, 해당 입고에 취소 변동이 있으면 cancelled로 표시한다.
                if (revision.getMovementType() == MovementType.CANCELLATION) {
                    cancelledReceipts.add(originalLine.getStockReceipt().getId());
                }
            }
        }

        Map<Long, List<StockReceiptResponse.Line>> linesByReceipt = new HashMap<>();
        for (StockReceiptLine line : lines) {
            // 최초 수량은 입고 상세에서 읽고, 유효 수량은 정정·취소 이력이 없으면 최초 수량과 같다.
            long quantity = line.getQuantity();
            StockReceiptResponse.Line response = new StockReceiptResponse.Line(line.getId(), line.getItem().getId(),
                    quantity, effectiveQuantities.getOrDefault(line.getId(), quantity));
            linesByReceipt.computeIfAbsent(line.getStockReceipt().getId(), id -> new ArrayList<>())
                    .add(response);
        }

        // 헤더 조회 순서를 유지하고, DB에 UTC로 저장된 입고 시각에 응답용 UTC 오프셋을 붙인다.
        return headers.stream()
                .map(header -> new StockReceiptResponse.Detail(header.getId(),
                        header.getReceivedAt().atOffset(ZoneOffset.UTC),
                        cancelledReceipts.contains(header.getId()),
                        linesByReceipt.getOrDefault(header.getId(), List.of())))
                .toList();
    }

    /** 한국 업무일 시작을 DB 조회에 사용하는 UTC 시각으로 변환한다. */
    private static LocalDateTime dayStartUtc(LocalDate date) {
        return date.atStartOfDay(BUSINESS_ZONE)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }
}
