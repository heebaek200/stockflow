package com.stockflow.stockflow.account.service;


import tools.jackson.databind.JsonNode;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.dto.StaffRequests.*;
import com.stockflow.stockflow.account.entity.*;
import com.stockflow.stockflow.account.repository.*;
import com.stockflow.stockflow.account.security.*;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.nio.charset.StandardCharsets;
import java.time.*;
import org.springframework.data.domain.Page;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점원 계정·최초 배정·비밀번호·삭제를 소유 범위와 트랜잭션으로 보호한다. */
@Service
public class StaffService {
    private final StaffRepository staff;
    private final StaffAssignmentRepository assignments;
    private final StaffAssignmentEventRepository events;
    private final OwnerRepository owners;
    private final StoreRepository stores;
    private final ObjectProvider<StaffEntitlementAccess> entitlement;
    private final PasswordEncoder passwords;
    private final LoginSessions sessions;
    private final Clock clock;
    private final org.springframework.transaction.support.TransactionTemplate transactions;

    public StaffService(StaffRepository staff, StaffAssignmentRepository assignments,
            StaffAssignmentEventRepository events, OwnerRepository owners, StoreRepository stores,
            ObjectProvider<StaffEntitlementAccess> entitlement, PasswordEncoder passwords,
            LoginSessions sessions, Clock clock, org.springframework.transaction.support.TransactionTemplate transactions) {
        this.staff = staff;
        this.assignments = assignments;
        this.events = events;
        this.owners = owners;
        this.stores = stores;
        this.entitlement = entitlement;
        this.passwords = passwords;
        this.sessions = sessions;
        this.clock = clock;
        this.transactions = transactions;
    }

    /** 점원·배정·최초 이력을 하나의 트랜잭션으로 생성한다. */
    public Created create(AccountPrincipal principal, Create request) {
        try {
            return transactions.execute(status -> createInTransaction(principal, request));
        } catch (DataIntegrityViolationException error) {
            // 생성 트랜잭션을 롤백한 뒤 최신 DB에서 확인하므로 과거 Hibernate 인덱스 이름에도 의존하지 않는다.
            if (duplicateKey(error) && staff.existsByLoginId(request.loginId())) {
                throw new BusinessException(ErrorCode.STAFF_LOGIN_ID_DUPLICATE);
            }
            throw error;
        }
    }

    private Created createInTransaction(AccountPrincipal principal, Create request) {
        Owner owner = manager(principal);
        Store store = stores.findById(request.storeId())
                .filter(value -> value.getOwner().getId().equals(owner.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        validatePassword(request.password(), "password");
        if (staff.existsByLoginId(request.loginId())) throw new BusinessException(ErrorCode.STAFF_LOGIN_ID_DUPLICATE);
        Staff member = staff.saveAndFlush(Staff.create(owner, request.loginId(), request.displayName(), passwords.encode(request.password())));
        StaffAssignment assignment = assignments.save(StaffAssignment.create(member, store,
                request.canViewDashboard(), request.canCorrectReceipt()));
        events.save(StaffAssignmentEvent.record(assignment, owner, now(), null));
        return new Created(member.getId(), store.getId(), member.getLoginId(), member.getDisplayName(),
                true, assignment.getCanViewDashboard(), assignment.getCanCorrectReceipt());
    }

    /** 소유 점주가 비밀번호와 인증 버전을 함께 변경한다. */
    @Transactional
    public void resetPassword(AccountPrincipal principal, long id, String password) {
        Owner owner = manager(principal);
        Staff member = owned(id, owner.getId());
        validatePassword(password, "newPassword");
        member.changePassword(passwords.encode(password));
    }

    /** 조회에는 활성 이용권을 요구하지 않고 소유 점포와 삭제 여부만 제한한다. */
    @Transactional(readOnly = true)
    public StaffPage list(AccountPrincipal principal, Long storeId, PaginationRequest pagination) {
        if (principal.role() != AccountRole.OWNER) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        if (storeId != null && stores.findByIdAndOwnerId(storeId, principal.accountId()).isEmpty()) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        Page<StaffAssignment> result = assignments.findOwnedPage(principal.accountId(), storeId,
                pagination.toPageRequest());
        return new StaffPage(result.getContent().stream().map(StaffService::view).toList(), pagination.page(), pagination.size(), result.getTotalElements());
    }

    /** 계정 잠금 후 배정을 잠가 회수·복원·계정 삭제와 직렬화한다. */
    @Transactional
    public Created changePermissions(AccountPrincipal principal, long id, Permissions request) {
        Owner owner = manager(principal);
        StaffAssignment assignment = ownedAssignment(id, owner.getId());
        if (assignment.getDeletedAt() != null) throw new BusinessException(ErrorCode.CONFLICT);
        if (assignment.getCanViewDashboard() != request.canViewDashboard().booleanValue()
                || assignment.getCanCorrectReceipt() != request.canCorrectReceipt().booleanValue()) {
            JsonNode before = assignment.permissions();
            assignment.changePermissions(request.canViewDashboard(), request.canCorrectReceipt());
            events.save(StaffAssignmentEvent.record(assignment, owner, now(), before));
        }
        return view(assignment);
    }

    /** 회수 재요청은 기존 시각과 이력을 유지하고 계정·인증 버전을 변경하지 않는다. */
    @Transactional
    public void revokeAssignment(AccountPrincipal principal, long id) {
        Owner owner = manager(principal);
        StaffAssignment assignment = ownedAssignment(id, owner.getId());
        if (assignment.getDeletedAt() == null) {
            JsonNode before = assignment.permissions();
            LocalDateTime now = now();
            assignment.delete(now);
            events.save(StaffAssignmentEvent.record(assignment, owner, now, before));
        }
    }

    /** 원래 점포의 배정 행을 복원하고 요청한 두 권한을 새로 적용한다. */
    @Transactional
    public Created restoreAssignment(AccountPrincipal principal, long id, Permissions request) {
        Owner owner = manager(principal);
        StaffAssignment assignment = ownedAssignment(id, owner.getId());
        if (assignment.getDeletedAt() == null) throw new BusinessException(ErrorCode.CONFLICT);
        JsonNode before = assignment.permissions();
        assignment.restore(request.canViewDashboard(), request.canCorrectReceipt());
        events.save(StaffAssignmentEvent.record(assignment, owner, now(), before));
        return view(assignment);
    }

    private StaffAssignment ownedAssignment(long id, long ownerId) {
        owned(id, ownerId);
        StaffAssignment assignment = assignments.findForUpdate(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_ERROR));
        if (assignment.getStore().getOwner().getId() != ownerId) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        return assignment;
    }

    private static Created view(StaffAssignment assignment) {
        Staff member = assignment.getStaff();
        boolean active = assignment.getDeletedAt() == null;
        return new Created(member.getId(), assignment.getStore().getId(), member.getLoginId(), member.getDisplayName(),
                active, active && assignment.getCanViewDashboard(), active && assignment.getCanCorrectReceipt());
    }

    /** 행 잠금 이후 본인 세션과 현재 비밀번호를 다시 검사해 변경 경합을 차단한다. */
    @Transactional
    public void changePassword(AccountPrincipal principal, String current, String password) {
        if (principal.role() != AccountRole.STAFF) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        Staff member = staff.findActiveForUpdate(principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
        if (!sessions.matchesStaffVersion(principal, member.getAccountUuid(), member.getAuthVersion())) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        if (current.getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(current, member.getPasswordHash())) {
            throw new BusinessException(ErrorCode.CURRENT_PASSWORD_INVALID);
        }
        validatePassword(password, "newPassword");
        member.changePassword(passwords.encode(password));
    }

    /** 계정·활성 배정·권한을 닫고 작업자 참조와 변경 이력을 보존한다. */
    @Transactional
    public void delete(AccountPrincipal principal, long id) {
        Owner owner = manager(principal);
        Staff member = owned(id, owner.getId());
        StaffAssignment assignment = assignments.findForUpdate(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_ERROR));
        if (!assignment.getStore().getOwner().getId().equals(owner.getId())) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }
        LocalDateTime now = now();
        if (assignment.getDeletedAt() == null) {
            JsonNode before = assignment.permissions();
            assignment.delete(now);
            events.save(StaffAssignmentEvent.record(assignment, owner, now, before));
        }
        member.delete(now);
    }

    private Staff owned(long id, long ownerId) {
        return staff.findActiveForUpdate(id).filter(value -> value.getOwner().getId() == ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    private Owner manager(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        StaffEntitlementAccess access = entitlement.getIfAvailable();
        if (access == null) throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        access.requireActive(principal.accountId());
        return owners.findById(principal.accountId()).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
    }

    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }

    private static void validatePassword(String value, String field) {
        if (value.codePointCount(0, value.length()) < 8 || value.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE, "비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.");
        }
    }

    private static boolean duplicateKey(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof java.sql.SQLException sql && sql.getErrorCode() == 1062) return true;
        }
        return false;
    }
}
