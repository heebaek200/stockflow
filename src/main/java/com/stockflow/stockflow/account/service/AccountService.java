package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.dto.CurrentAccount.OwnerContext;
import com.stockflow.stockflow.account.dto.CurrentAccount.StaffContext;
import com.stockflow.stockflow.account.dto.CurrentAccount;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerWithdrawal;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.account.entity.StaffAssignment;
import com.stockflow.stockflow.account.enums.SignupMethod;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.repository.StaffRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import com.stockflow.stockflow.billing.service.EntitlementAccessService;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 직접 가입을 처리하고 DB에 저장된 최신 계정·권한을 조회한다. */
@Service
public class AccountService {
    private static final Logger log = LoggerFactory.getLogger(AccountService.class);
    private final OwnerRepository owners;
    private final StaffRepository staff;
    private final EntityManager entities;
    private final PasswordEncoder passwords;
    private final EmailVerification verification;
    private final TransactionTemplate transactions;
    private final LoginSessions sessions;
    private final EntitlementAccessService entitlementAccess;
    private final Clock clock;
    private final OwnerPasswordAttempts passwordAttempts;
    private final String dummyHash;

    public AccountService(OwnerRepository owners, StaffRepository staff, EntityManager entities,
            PasswordEncoder passwords, EmailVerification verification, TransactionTemplate transactions,
            LoginSessions sessions, EntitlementAccessService entitlementAccess, Clock clock,
            OwnerPasswordAttempts passwordAttempts) {
        this.owners = owners;
        this.staff = staff;
        this.entities = entities;
        this.passwords = passwords;
        this.verification = verification;
        this.transactions = transactions;
        this.sessions = sessions;
        this.entitlementAccess = entitlementAccess;
        this.clock = clock;
        this.passwordAttempts = passwordAttempts;
        this.dummyHash = passwords.encode(java.util.UUID.randomUUID().toString());
    }

    /** 일회용 가입 확인 토큰을 이 제출 요청에 할당한 뒤 계정을 생성한다. */
    public long signup(String rawEmail, String displayName, String password, String proof) {
        String email = EmailVerification.normalize(rawEmail);
        validateNewPassword(password, "password");
        EmailVerification.Reservation reservation = verification.reserve(proof, email);
        Long id;
        try {
            id = transactions.execute(status -> {
                if (findOwner(email) != null) {
                    throw new BusinessException(ErrorCode.OWNER_EMAIL_DUPLICATE);
                }
                Owner saved = owners.saveAndFlush(Owner.directSignup(email, displayName.strip(), passwords.encode(password)));
                return saved.getId();
            });
        } catch (BusinessException error) {
            finish(reservation, false);
            throw error;
        } catch (DataIntegrityViolationException error) {
            finish(reservation, false);
            if (findOwner(email) != null) {
                throw new BusinessException(ErrorCode.OWNER_EMAIL_DUPLICATE);
            }
            throw error;
        }
        finish(reservation, true);
        return id;
    }

    /** 이메일로 직접 가입한 점주의 로그인 정보를 확인한다. */
    @Transactional(readOnly = true)
    public LoginSessions.Login loginOwner(String rawEmail, String password) {
        Owner owner = findOwner(EmailVerification.normalize(rawEmail));
        verifyPassword(password, owner == null ? null : owner.getPasswordHash());
        return sessions.start(owner.getId(), AccountRole.OWNER, owner.getAccountUuid(), owner.getAuthVersion());
    }

    /** 삭제되지 않은 점원 계정의 로그인 정보를 확인한다. */
    @Transactional(readOnly = true)
    public LoginSessions.Login loginStaff(String loginId, String password) {
        Staff member = entities.createQuery("""
                SELECT s FROM Staff s WHERE s.loginId = :loginId
                AND s.deletedAt IS NULL AND EXISTS (SELECT o.id FROM Owner o WHERE o.id = s.owner.id)
                """, Staff.class).setParameter("loginId", loginId).getSingleResultOrNull();
        verifyPassword(password, member == null ? null : member.getPasswordHash());
        return sessions.start(member.getId(), AccountRole.STAFF, member.getAccountUuid(), member.getAuthVersion());
    }

    /** 인증된 계정의 최신 점포 배정, 권한과 이용권 상태를 반환한다. */
    @Transactional(readOnly = true)
    public CurrentAccount current(AccountPrincipal principal) {
        return switch (principal.role()) {
            case OWNER -> ownerContext(principal.accountId());
            case STAFF -> staffContext(principal.accountId());
        };
    }

    /** 본인 계정의 표시 이름을 변경하고 저장한 값을 반환한다. */
    @Transactional
    public String changeOwnerDisplayName(AccountPrincipal principal, String rawName) {
        Owner owner = ownerForUpdate(principal);
        String displayName = rawName.strip();
        if (displayName.isEmpty() || displayName.codePointCount(0, displayName.length()) > 100) {
            throw new InvalidFieldException("displayName", FieldErrorCode.OUT_OF_RANGE,
                    "닉네임은 1자 이상, 100자 이하여야 합니다.");
        }
        owner.changeDisplayName(displayName);
        return displayName;
    }

    /** 현재 비밀번호가 일치하는 이메일 가입 점주만 비밀번호를 변경한다. */
    @Transactional
    public LoginSessions.Login changeOwnerPassword(AccountPrincipal principal, String currentPassword, String newPassword) {
        Owner owner = ownerForUpdate(principal);
        requireCurrentOwnerPassword(principal, owner, currentPassword);
        validateNewPassword(newPassword, "newPassword");
        if (newPassword.equals(currentPassword)) {
            throw new InvalidFieldException("newPassword", FieldErrorCode.INVALID_VALUE,
                    "현재 비밀번호와 다른 비밀번호를 입력해 주세요.");
        }
        owner.changePassword(passwords.encode(newPassword));
        // Redis 생성이 실패하면 DB 비밀번호 및 버전 변경도 롤백한다.
        // 새 세션은 DB의 새 버전이 커밋된 후부터 유효하다.
        return sessions.start(owner.getId(), AccountRole.OWNER, owner.getAccountUuid(), owner.getAuthVersion());
    }

    /** 본인 비밀번호와 탈퇴 조건을 확인하고 업무 이력의 점주 ID를 보존한다. */
    @Transactional
    public void withdrawOwner(AccountPrincipal principal, String currentPassword, boolean confirmStores) {
        Owner owner = ownerForUpdate(principal);
        requireCurrentOwnerPassword(principal, owner, currentPassword);
        if (owner.getPendingPayment() != null || owner.getPendingRefund() != null) {
            throw new BusinessException(ErrorCode.BILLING_OPERATION_IN_PROGRESS);
        }
        if (entitlementAccess.hasUnexpiredEntitlement(owner.getId())) {
            throw new BusinessException(ErrorCode.OWNER_WITHDRAWAL_ENTITLEMENT);
        }
        if (!confirmStores && !entities.createQuery("""
                SELECT s.id FROM Store s WHERE s.owner.id = :ownerId
                """, Long.class).setParameter("ownerId", owner.getId()).setMaxResults(1).getResultList().isEmpty()) {
            throw new BusinessException(ErrorCode.OWNER_WITHDRAWAL_STORE_CONFIRMATION);
        }
        LocalDateTime withdrawnAt = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        entities.persist(new OwnerWithdrawal(owner, withdrawnAt));
        entities.flush();
        // JOINED 상위 행은 업무 이력의 FK이므로 활성 계정 테이블에서만 제거한다.
        entities.createNativeQuery("DELETE FROM owner WHERE id = :ownerId")
                .setParameter("ownerId", owner.getId()).executeUpdate();
        entities.clear();
    }

    private void requireCurrentOwnerPassword(AccountPrincipal principal, Owner owner, String currentPassword) {
        if (!canChangePassword(owner)) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        if (!sessions.matchesOwnerVersion(principal, owner.getAccountUuid(), owner.getAuthVersion())) {
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        // 두 작업은 같은 점주 행을 잠근 뒤 확인하므로 여러 서버에서도 시도 순서가 유지된다.
        String uuid = owner.getAccountUuid();
        passwordAttempts.requireAvailable(uuid);
        if (exceedsPasswordLimit(currentPassword) || !passwords.matches(currentPassword, owner.getPasswordHash())) {
            passwordAttempts.reject(uuid);
        }
        passwordAttempts.clear(uuid);
    }

    private Owner ownerForUpdate(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        Owner owner = entities.find(Owner.class, principal.accountId(), LockModeType.PESSIMISTIC_WRITE);
        if (owner == null) throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        return owner;
    }

    private static boolean canChangePassword(Owner owner) {
        return owner.getSignupMethod() == SignupMethod.EMAIL && owner.getPasswordHash() != null;
    }

    private CurrentAccount ownerContext(long ownerId) {
        Owner owner = owners.findById(ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
        List<Long> storeIds = entities.createQuery("""
                SELECT s.id FROM Store s WHERE s.owner.id = :ownerId ORDER BY s.id
                """, Long.class).setParameter("ownerId", ownerId).getResultList();
        boolean complete = !entities.createQuery("""
                SELECT step.store.id FROM StoreOnboardingStep step
                WHERE step.store.owner.id = :ownerId AND step.completedAt IS NOT NULL
                GROUP BY step.store.id HAVING COUNT(DISTINCT step.stepCode) = :count
                """, Long.class).setParameter("ownerId", ownerId)
                .setParameter("count", (long) OnboardingStepCode.values().length).setMaxResults(1)
                .getResultList().isEmpty();
        EntitlementState entitlement = entitlement(ownerId);
        return new CurrentAccount(ownerId, AccountRole.OWNER, owner.getDisplayName(),
                entitlement == EntitlementState.ACTIVE,
                new OwnerContext(complete, storeIds, entitlement, canChangePassword(owner)), null);
    }

    private CurrentAccount staffContext(long staffId) {
        Staff member = staff.findById(staffId)
                .filter(item -> item.getDeletedAt() == null && owners.existsById(item.getOwner().getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
        StaffAssignment assignment = entities.createQuery("""
                SELECT a FROM StaffAssignment a JOIN FETCH a.store
                WHERE a.staff.id = :staffId AND a.deletedAt IS NULL
                """, StaffAssignment.class).setParameter("staffId", staffId).getSingleResultOrNull();
        if (assignment == null) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        Store store = assignment.getStore();
        long ownerId = member.getOwner().getId();
        if (store.getOwner().getId() != ownerId) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
        boolean active = entitlement(ownerId) == EntitlementState.ACTIVE;
        return new CurrentAccount(staffId, AccountRole.STAFF, member.getDisplayName(), active, null,
                new StaffContext(store.getId(), active ? store.getName() : null,
                        assignment.getCanViewDashboard(), assignment.getCanCorrectReceipt()));
    }

    private EntitlementState entitlement(long ownerId) {
        return entitlementAccess.state(ownerId);
    }

    private Owner findOwner(String email) {
        return entities.createQuery("""
                SELECT o FROM Owner o WHERE o.signupMethod = :method AND LOWER(TRIM(o.email)) = :email
                """, Owner.class).setParameter("method", SignupMethod.EMAIL).setParameter("email", email)
                .getSingleResultOrNull();
    }

    private void verifyPassword(String password, String hash) {
        if (exceedsPasswordLimit(password) || !passwords.matches(password, hash == null ? dummyHash : hash) || hash == null) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
    }

    private static boolean exceedsPasswordLimit(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > 72;
    }

    private static void validateNewPassword(String password, String field) {
        if (password.codePointCount(0, password.length()) < 8 || exceedsPasswordLimit(password)) {
            throw new InvalidFieldException(field, FieldErrorCode.OUT_OF_RANGE,
                    "비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.");
        }
    }

    private void finish(EmailVerification.Reservation reservation, boolean committed) {
        try {
            verification.finish(reservation, committed);
        } catch (RuntimeException error) {
            // 가입 확인 토큰은 예약 상태로 만료될 때까지 재사용할 수 없으며, 계정 중복은 MySQL 고유 제약으로 차단한다.
            log.warn("Could not finalize signup verification type={}", error.getClass().getSimpleName());
        }
    }
}
