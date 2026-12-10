package com.stockflow.stockflow.ordering.service;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.account.service.StoreAuthorization;
import com.stockflow.stockflow.billing.service.EntitlementAccessService;
import com.stockflow.stockflow.inventory.entity.Item;
import com.stockflow.stockflow.inventory.repository.ItemRepository;
import com.stockflow.stockflow.ordering.entity.*;
import com.stockflow.stockflow.ordering.repository.*;
import com.stockflow.stockflow.store.repository.StoreRepository;

import java.time.*;
import java.util.*;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 점주 소유 거래처와 점포 발주를 재고와 독립적으로 관리한다.
 */
@Service
public class PurchaseService {
    public record SupplierView(long id, String name, String contact) {
    }

    public record Line(long itemId, String itemName, long quantity) {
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
        return new OrderView(order.getId(), order.getSupplier().getId(), order.getSupplier().getName(), order.getOrderedOn(),
                lines.findByPurchaseOrder_IdOrderByIdAsc(order.getId()).stream()
                        .map(line -> new Line(line.getItem().getId(), line.getItem().getName(), line.getQuantity())).toList());
    }

    @Transactional(readOnly = true)
    public PageView<SupplierView> suppliers(AccountPrincipal principal, int page, int size) {
        owner(principal);
        var result = suppliers.findByOwner_IdAndDeletedAtIsNullOrderByIdDesc(principal.accountId(), PageRequest.of(page, size));
        return new PageView<>(result.getContent().stream().map(this::view).toList(), page, size, result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public SupplierView supplier(AccountPrincipal principal, long id) {
        owner(principal);
        return view(supplier(id, principal.accountId(), true));
    }

    @Transactional
    public SupplierView createSupplier(AccountPrincipal principal, String name, String contact) {
        owner(principal);
        entitlement.requireActiveEntitlement(principal.accountId());
        var owner = owners.findById(principal.accountId()).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return view(suppliers.save(Supplier.create(owner, name, contact)));
    }

    @Transactional
    public SupplierView updateSupplier(AccountPrincipal principal, long id, String name, String contact) {
        owner(principal);
        entitlement.requireActiveEntitlement(principal.accountId());
        var supplier = lockedSupplier(id, principal.accountId());
        if (supplier.getDeletedAt() != null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        supplier.update(name, contact);
        return view(supplier);
    }

    @Transactional
    public void deleteSupplier(AccountPrincipal principal, long id) {
        owner(principal);
        entitlement.requireActiveEntitlement(principal.accountId());
        var supplier = lockedSupplier(id, principal.accountId());
        if (supplier.getDeletedAt() != null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        supplier.markDeleted(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
    }

    @Transactional(readOnly = true)
    public PageView<OrderView> orders(AccountPrincipal principal, long storeId, LocalDate from, LocalDate to, Long itemId, int page, int size) {
        scope(principal, storeId, false);
        if (from != null && to != null && from.isAfter(to))
            PurchaseValidation.fail("fromDate", FieldErrorCode.INVALID_VALUE);
        if (itemId != null && itemId <= 0) PurchaseValidation.fail("itemId", FieldErrorCode.OUT_OF_RANGE);
        var result = orders.search(storeId, from, to, itemId, PageRequest.of(page, size));
        return new PageView<>(result.getContent().stream().map(this::view).toList(), page, size, result.getTotalElements());
    }

    @Transactional(readOnly = true)
    public OrderView order(AccountPrincipal principal, long storeId, long id) {
        scope(principal, storeId, false);
        return view(order(id, storeId));
    }

    @Transactional
    public OrderView saveOrder(AccountPrincipal principal, long storeId, Long id, OrderInput input) {
        scope(principal, storeId, true);
        if (input.supplierId() == null) PurchaseValidation.fail("supplierId", FieldErrorCode.REQUIRED);
        if (input.supplierId() <= 0) PurchaseValidation.fail("supplierId", FieldErrorCode.OUT_OF_RANGE);
        if (input.items() == null || input.items().isEmpty()) PurchaseValidation.fail("items", FieldErrorCode.REQUIRED);
        if (input.items().stream().anyMatch(Objects::isNull))
            PurchaseValidation.fail("items", FieldErrorCode.INVALID_VALUE);
        PurchaseValidation.order(input.orderedOn(), input.items().stream().map(LineInput::itemId).toList(), input.items().stream().map(LineInput::quantity).toList());
        PurchaseOrder existing = id == null ? null : orders.findLocked(id, storeId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        var oldLines = existing == null ? List.<PurchaseOrderLine>of() : lines.findByPurchaseOrder_IdOrderByIdAsc(id);
        Set<Long> oldItems = new HashSet<>();
        oldLines.forEach(line -> oldItems.add(line.getItem().getId()));
        var supplier = lockedSupplier(input.supplierId(), principal.accountId());
        if (supplier.getDeletedAt() != null && (existing == null || !existing.getSupplier().getId().equals(supplier.getId())))
            PurchaseValidation.fail("supplierId", FieldErrorCode.INVALID_VALUE);
        List<Item> selected = new ArrayList<>();
        for (int i = 0; i < input.items().size(); i++) {
            long itemId = input.items().get(i).itemId();
            var item = items.findLockedByStore_IdAndId(storeId, itemId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
            if (item.getDeletedAt() != null && !oldItems.contains(itemId))
                PurchaseValidation.fail("items[" + i + "].itemId", FieldErrorCode.INVALID_VALUE);
            selected.add(item);
        }
        var result = existing == null ? orders.save(PurchaseOrder.create(stores.getReferenceById(storeId), supplier, input.orderedOn())) : existing;
        if (existing != null) {
            result.update(supplier, input.orderedOn());
            lines.deleteAll(oldLines);
            lines.flush();
        }
        for (int i = 0; i < selected.size(); i++)
            lines.save(PurchaseOrderLine.create(result, selected.get(i), input.items().get(i).quantity()));
        lines.flush();
        return view(result);
    }

    @Transactional
    public void deleteOrder(AccountPrincipal principal, long storeId, long id) {
        scope(principal, storeId, true);
        orders.findLocked(id, storeId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND)).markDeleted(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
    }
}
