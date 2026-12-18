package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.StaffAssignment;
import com.stockflow.stockflow.account.repository.StaffAssignmentRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 업무 서비스에서 호출할 점포 범위·현재 배정·독립 권한 검사 계약이다.
 */
@Service
public class StoreAuthorization {
    /**
     * 점원 접근이 허용된 API에서 사용한다. 점주 전용 API의 역할 검사를 대체하지 않는다.
     */
    public enum Permission {STORE_READ, STORE_WRITE, DASHBOARD, RECEIPT_CORRECTION}

    /**
     * 트랜잭션 종료 뒤에도 안전하게 사용할 수 있는 검사 완료 소유 범위다.
     */
    public record Scope(long storeId, long ownerId) {
    }

    private final StoreRepository stores;
    private final StaffAssignmentRepository assignments;
    private final ObjectProvider<StaffEntitlementAccess> entitlement;

    public StoreAuthorization(StoreRepository stores, StaffAssignmentRepository assignments,
                              ObjectProvider<StaffEntitlementAccess> entitlement) {
        this.stores = stores;
        this.assignments = assignments;
        this.entitlement = entitlement;
    }

    /**
     * 업무 처리 전에 호출한다. 기존 영속성 컨텍스트나 과거 스냅샷 대신 최신 커밋 상태를 검사한다.
     */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Scope require(AccountPrincipal principal, long storeId, Permission permission) {
        return require(principal, storeId, permission, ErrorCode.ACCESS_DENIED);
    }

    /**
     * 품목·재고 조회의 STORE_READ 계약에 따라 활성 배정이 없으면 점포를 찾을 수 없는 것으로 처리한다.
     */
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public Scope requireInventoryRead(AccountPrincipal principal, long storeId) {
        return require(principal, storeId, Permission.STORE_READ, ErrorCode.RESOURCE_NOT_FOUND);
    }

    private Scope require(AccountPrincipal principal, long storeId, Permission permission, ErrorCode inactiveAssignmentCode) {
        Store store = stores.findById(storeId).orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        long ownerId = store.getOwner().getId();
        boolean operation = permission == Permission.STORE_WRITE || permission == Permission.RECEIPT_CORRECTION;
        if (principal.role() == AccountRole.OWNER) {
            if (principal.accountId() != ownerId) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
            if (operation) requireActive(ownerId, false);
        } else {
            StaffAssignment assignment = assignments.findCurrentByStaffId(principal.accountId())
                    .orElseThrow(() -> new BusinessException(inactiveAssignmentCode));
            if (assignment.getStore().getId() != storeId || assignment.getStaff().getOwner().getId() != ownerId) {
                throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
            }
            if (assignment.getDeletedAt() != null) {
                throw new BusinessException(inactiveAssignmentCode);
            }
            if ((permission == Permission.DASHBOARD && !assignment.getCanViewDashboard())
                    || (permission == Permission.RECEIPT_CORRECTION && !assignment.getCanCorrectReceipt())) {
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }
            requireActive(ownerId, !operation);
        }
        return new Scope(storeId, ownerId);
    }

    private void requireActive(long ownerId, boolean staffRead) {
        StaffEntitlementAccess access = entitlement.getIfAvailable();
        if (access == null) throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        try {
            access.requireActive(ownerId);
        } catch (BusinessException error) {
            // 점원 조회 API는 이용권 만료도 접근 권한 오류로 반환하는 기존 계약을 유지한다.
            if (staffRead && error.code() == ErrorCode.ENTITLEMENT_REQUIRED) {
                throw new BusinessException(ErrorCode.ACCESS_DENIED);
            }
            throw error;
        }
    }
}
