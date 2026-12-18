package com.stockflow.stockflow.ordering.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.billing.service.EntitlementAccessService;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.ordering.entity.*;
import com.stockflow.stockflow.ordering.repository.*;
import com.stockflow.stockflow.store.repository.StoreRepository;

import java.time.*;
import java.util.*;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 점주 소유 거래처와 점포 발주를 재고와 독립적으로 관리한다.
 */
@Service
public class PurchaseService {
    public record SupplierView(long id, String name, String contact) {
    }

    public record Line(long itemId, String itemName, long quantity, InventoryUnit baseUnit) {
    }

    public record OrderView(long id, long supplierId, String supplierName, LocalDate orderedOn, List<Line> items) {
    }

    public record PageView<T>(List<T> items, int page, int size, long totalElements) {
    }

    public record LineInput(Long itemId, Long quantity) {
    }

    public record OrderInput(Long supplierId, LocalDate orderedOn, List<LineInput> items) {
    }

    private final SupplierRepository suppliers;
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderLineRepository lines;
    private final ItemRepository items;
    private final StoreRepository stores;
    private final OwnerRepository owners;
    private final StoreAuthorization authorization;
    private final EntitlementAccessService entitlement;
    private final Clock clock;

    public PurchaseService(SupplierRepository suppliers, PurchaseOrderRepository orders, PurchaseOrderLineRepository lines,
                           ItemRepository items, StoreRepository stores, OwnerRepository owners, StoreAuthorization authorization,
                           EntitlementAccessService entitlement, Clock clock) {
        this.suppliers = suppliers;
        this.orders = orders;
        this.lines = lines;
        this.items = items;
        this.stores = stores;
        this.owners = owners;
        this.authorization = authorization;
        this.entitlement = entitlement;
        this.clock = clock;
    }

    private static void owner(AccountPrincipal principal) {
        if (principal == null || principal.role() != AccountRole.OWNER)
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    private void scope(AccountPrincipal principal, long storeId, boolean write) {
        owner(principal);
        authorization.require(principal, storeId, write ? StoreAuthorization.Permission.STORE_WRITE : StoreAuthorization.Permission.STORE_READ);
    }

    private Supplier supplier(long id, long ownerId, boolean active) {
        return (active ? suppliers.findByIdAndOwner_IdAndDeletedAtIsNull(id, ownerId) : suppliers.findByIdAndOwner_Id(id, ownerId))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    private Supplier lockedSupplier(long id, long ownerId) {
        return suppliers.findLocked(id, ownerId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    private PurchaseOrder order(long id, long storeId) {
        return orders.findByIdAndStore_IdAndDeletedAtIsNull(id, storeId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    private SupplierView view(Supplier supplier) {
        return new SupplierView(supplier.getId(), supplier.getName(), supplier.getContact());
    }

    private OrderView view(PurchaseOrder order) {
        return view(order, lines.findPageLines(List.of(order.getId())));
    }

    /** 이미 조회한 상세를 응답으로 변환해 목록에서 개별 상세 조회를 발생시키지 않는다. */
    private OrderView view(PurchaseOrder order, List<PurchaseOrderLine> detail) {
        return new OrderView(order.getId(), order.getSupplier().getId(), order.getSupplier().getName(), order.getOrderedOn(),
                detail.stream()
                        .map(line -> new Line(line.getItem().getId(), line.getItem().getName(), line.getQuantity(), line.getBaseUnit())).toList());
    }

    /** 활성 거래처를 ID 내림차순 페이지로 조회한다. */
    @Transactional(readOnly = true)
    public PageView<SupplierView> suppliers(AccountPrincipal principal, PaginationRequest pagination) {
        owner(principal);
        Page<Supplier> result = suppliers.findByOwner_IdAndDeletedAtIsNullOrderByIdDesc(principal.accountId(), pagination.toPageRequest());
        return new PageView<>(result.getContent().stream().map(this::view).toList(), pagination.page(), pagination.size(), result.getTotalElements());
    }

    /** 활성 거래처 상세를 소유 범위에서 조회한다. */
    @Transactional(readOnly = true)
    public SupplierView supplier(AccountPrincipal principal, long id) {
        owner(principal);
        return view(supplier(id, principal.accountId(), true));
    }

    /** 활성 이용권 점주의 거래처를 등록한다. */
    @Transactional
    public SupplierView createSupplier(AccountPrincipal principal, String name, String contact) {
        owner(principal);
        entitlement.requireActiveEntitlement(principal.accountId());
        Owner owner = owners.findById(principal.accountId()).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return view(suppliers.save(Supplier.create(owner, name, contact)));
    }

    /** 활성 이용권과 소유 범위를 검사하고 거래처를 수정한다. */
    @Transactional
    public SupplierView updateSupplier(AccountPrincipal principal, long id, String name, String contact) {
        owner(principal);
        entitlement.requireActiveEntitlement(principal.accountId());
        Supplier supplier = lockedSupplier(id, principal.accountId());
        if (supplier.getDeletedAt() != null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        supplier.update(name, contact);
        return view(supplier);
    }

    /** 거래처를 논리 삭제하고 과거 발주 참조를 보존한다. */
    @Transactional
    public void deleteSupplier(AccountPrincipal principal, long id) {
        owner(principal);
        entitlement.requireActiveEntitlement(principal.accountId());
        Supplier supplier = lockedSupplier(id, principal.accountId());
        if (supplier.getDeletedAt() != null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        supplier.markDeleted(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
    }

    /** 발주 헤더 페이지와 상세를 일괄 조회하고 입력 순서로 조립한다. */
    @Transactional(readOnly = true)
    public PageView<OrderView> orders(AccountPrincipal principal, long storeId, LocalDate from, LocalDate to, Long itemId, PaginationRequest pagination) {
        scope(principal, storeId, false);
        if (from != null && to != null && from.isAfter(to))
            PurchaseValidation.fail("fromDate", FieldErrorCode.INVALID_VALUE);
        if (itemId != null && itemId <= 0) PurchaseValidation.fail("itemId", FieldErrorCode.OUT_OF_RANGE);
        Page<PurchaseOrder> result = orders.search(storeId, from, to, itemId, pagination.toPageRequest());
        // 헤더는 거래처를 함께 읽고 상세는 품목을 함께 읽어 지연 로딩 추가 조회도 막는다.
        Map<Long, List<PurchaseOrderLine>> grouped = new HashMap<>();
        if (!result.isEmpty()) {
            List<Long> ids = result.getContent().stream().map(PurchaseOrder::getId).toList();
            for (PurchaseOrderLine line : lines.findPageLines(ids)) {
                grouped.computeIfAbsent(line.getPurchaseOrder().getId(), ignored -> new ArrayList<>()).add(line);
            }
        }
        return new PageView<>(result.getContent().stream().map(order -> view(order, grouped.getOrDefault(order.getId(), List.of()))).toList(), pagination.page(), pagination.size(), result.getTotalElements());
    }

    /** 소유 점포의 활성 발주 상세를 조회한다. */
    @Transactional(readOnly = true)
    public OrderView order(AccountPrincipal principal, long storeId, long id) {
        scope(principal, storeId, false);
        return view(order(id, storeId));
    }

    /** 헤더·거래처·품목 잠금 이후 발주와 상세를 원자적으로 저장한다. */
    @Transactional
    public OrderView saveOrder(AccountPrincipal principal, long storeId, Long id, OrderInput input) {
        scope(principal, storeId, true);
        if (input.supplierId() == null) PurchaseValidation.fail("supplierId", FieldErrorCode.REQUIRED);
        if (input.supplierId() <= 0) PurchaseValidation.fail("supplierId", FieldErrorCode.OUT_OF_RANGE);
        if (input.items() == null || input.items().isEmpty()) PurchaseValidation.fail("items", FieldErrorCode.REQUIRED);
        if (input.items().stream().anyMatch(Objects::isNull))
            PurchaseValidation.fail("items", FieldErrorCode.INVALID_VALUE);
        PurchaseValidation.order(input.orderedOn(), input.items().stream().map(LineInput::itemId).toList(), input.items().stream().map(LineInput::quantity).toList());
        // 같은 발주 수정·삭제를 헤더에서 직렬화한 뒤 기존 상세를 읽는다.
        PurchaseOrder existing = id == null ? null : orders.findLocked(id, storeId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        List<PurchaseOrderLine> oldLines = existing == null ? List.of() : lines.findByPurchaseOrder_IdOrderByIdAsc(id);
        Set<Long> oldItems = new HashSet<>();
        oldLines.forEach(line -> oldItems.add(line.getItem().getId()));
        Map<Long, PurchaseOrderLine> previousLines = new HashMap<>();
        oldLines.forEach(line -> previousLines.put(line.getItem().getId(), line));
        for (int i = 0; i < input.items().size(); i++) {
            LineInput requested = input.items().get(i);
            PurchaseOrderLine previous = previousLines.get(requested.itemId());
            if (previous != null && previous.getBaseUnit() == null && !previous.getQuantity().equals(requested.quantity()))
                PurchaseValidation.fail("items[" + i + "].quantity", FieldErrorCode.INVALID_VALUE);
        }
        // 거래처 삭제와 신규 발주 선택이 서로 앞선 삭제 상태를 누락하지 않도록 잠근다.
        Supplier supplier = lockedSupplier(input.supplierId(), principal.accountId());
        if (supplier.getDeletedAt() != null && (existing == null || !existing.getSupplier().getId().equals(supplier.getId())))
            PurchaseValidation.fail("supplierId", FieldErrorCode.INVALID_VALUE);
        List<Item> selected = new ArrayList<>();
        Map<Long, Item> lockedItems = new HashMap<>();
        // 실입고와 같은 ID 오름차순으로 잠그되 입력 배열과 수량은 정렬하지 않는다.
        for (Long itemId : input.items().stream().map(LineInput::itemId).sorted().toList()) {
            lockedItems.put(itemId, items.findLockedByStore_IdAndId(storeId, itemId)
                    .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND)));
        }
        for (int i = 0; i < input.items().size(); i++) {
            long itemId = input.items().get(i).itemId();
            Item item = lockedItems.get(itemId);
            if (item.getDeletedAt() != null && !oldItems.contains(itemId))
                PurchaseValidation.fail("items[" + i + "].itemId", FieldErrorCode.INVALID_VALUE);
            selected.add(item);
        }
        PurchaseOrder result = existing == null ? orders.save(PurchaseOrder.create(stores.getReferenceById(storeId), supplier, input.orderedOn())) : existing;
        if (existing != null) {
            result.update(supplier, input.orderedOn());
            lines.deleteAll(oldLines);
            // 같은 발주·품목 고유 키를 재사용하기 전에 기존 상세 DELETE를 DB에 반영한다.
            // 뒤의 INSERT 실패 시 헤더 변경과 DELETE도 같은 트랜잭션에서 롤백된다.
            lines.flush();
        }
        for (int i = 0; i < selected.size(); i++) {
            Item item = selected.get(i);
            PurchaseOrderLine previous = previousLines.get(item.getId());
            InventoryUnit unit = previous == null ? item.getBaseUnit() : previous.getBaseUnit();
            lines.save(PurchaseOrderLine.create(result, item, input.items().get(i).quantity(), unit));
        }
        // 상세의 DB 제약 오류를 응답 생성 전에 확인한다. 커밋하거나 부분 저장하지 않는다.
        lines.flush();
        return view(result);
    }

    /** 발주 헤더 잠금 후 상세를 보존하면서 논리 삭제한다. */
    @Transactional
    public void deleteOrder(AccountPrincipal principal, long storeId, long id) {
        scope(principal, storeId, true);
        orders.findLocked(id, storeId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND)).markDeleted(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
    }
}
