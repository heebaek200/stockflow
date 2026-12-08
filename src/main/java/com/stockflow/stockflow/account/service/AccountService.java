package com.stockflow.stockflow.account.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.error.FieldErrorCode;
import com.stockflow.stockflow._core.error.InvalidFieldException;
import com.stockflow.stockflow.account.dto.CurrentAccount.OwnerContext;
import com.stockflow.stockflow.account.dto.CurrentAccount.StaffContext;
import com.stockflow.stockflow.account.dto.CurrentAccount;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.Staff;
import com.stockflow.stockflow.account.entity.StaffAssignment;
import com.stockflow.stockflow.account.enums.SignupMethod;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.repository.StaffRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.billing.enums.EntitlementState;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import jakarta.persistence.EntityManager;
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
    private final Clock clock;
    private final String dummyHash;

    public AccountService(OwnerRepository owners, StaffRepository staff, EntityManager entities,
            PasswordEncoder passwords, EmailVerification verification, TransactionTemplate transactions,
            LoginSessions sessions, Clock clock) {
        this.owners = owners;
        this.staff = staff;
        this.entities = entities;
        this.passwords = passwords;
        this.verification = verification;
        this.transactions = transactions;
        this.sessions = sessions;
        this.clock = clock;
        this.dummyHash = passwords.encode(java.util.UUID.randomUUID().toString());
    }

    /** 일회용 가입 확인 토큰을 이 제출 요청에 할당한 뒤 계정을 생성한다. */
    public long signup(String rawEmail, String displayName, String password, String proof) {
        String email = EmailVerification.normalize(rawEmail);
        if (password.codePointCount(0, password.length()) < 8 || exceedsPasswordLimit(password)) {
            throw new InvalidFieldException("password", FieldErrorCode.OUT_OF_RANGE,
                    "비밀번호는 8자 이상, UTF-8로 72바이트 이하여야 합니다.");
        }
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
        return sessions.start(owner.getId(), AccountRole.OWNER);
    }

    /** 삭제되지 않은 점원 계정의 로그인 정보를 확인한다. */
    @Transactional(readOnly = true)
    public LoginSessions.Login loginStaff(String loginId, String password) {
        Staff member = entities.createQuery("""
                SELECT s FROM Staff s WHERE s.loginId = :loginId AND s.deletedAt IS NULL
                """, Staff.class).setParameter("loginId", loginId).getSingleResultOrNull();
        verifyPassword(password, member == null ? null : member.getPasswordHash());
        return sessions.startStaff(member.getId(), member.getAuthVersion());
    }

    /** 인증된 계정의 최신 점포 배정, 권한과 이용권 상태를 반환한다. */
    @Transactional(readOnly = true)
    public CurrentAccount current(AccountPrincipal principal) {
        return switch (principal.role()) {
            case OWNER -> ownerContext(principal.accountId());
            case STAFF -> staffContext(principal.accountId());
        };
    }

    private CurrentAccount ownerContext(long ownerId) {
        Owner owner = owners.findById(ownerId).orElseThrow(() -> new BusinessException(ErrorCode.UNAUTHENTICATED));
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
                entitlement == EntitlementState.ACTIVE, new OwnerContext(complete, storeIds, entitlement), null);
    }

    private CurrentAccount staffContext(long staffId) {
        Staff member = staff.findById(staffId).filter(item -> item.getDeletedAt() == null)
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
        return new CurrentAccount(staffId, AccountRole.STAFF, member.getDisplayName(),
                entitlement(ownerId) == EntitlementState.ACTIVE, null,
                new StaffContext(store.getId(), assignment.getCanViewDashboard(), assignment.getCanCorrectReceipt()));
    }

    private EntitlementState entitlement(long ownerId) {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        List<Long> active = entities.createQuery("""
                SELECT e.id FROM Entitlement e
                WHERE e.owner.id = :ownerId AND e.startsAt <= :now AND e.expiresAt > :now
                  AND NOT EXISTS (SELECT r.id FROM Refund r WHERE r.payment.id = e.payment.id
                    AND r.status = com.stockflow.stockflow.billing.enums.RefundStatus.SUCCEEDED)
                """, Long.class).setParameter("ownerId", ownerId).setParameter("now", now)
                .setMaxResults(1).getResultList();
        if (!active.isEmpty()) {
            return EntitlementState.ACTIVE;
        }
        boolean existing = !entities.createQuery("""
                SELECT e.id FROM Entitlement e WHERE e.owner.id = :ownerId
                """, Long.class).setParameter("ownerId", ownerId).setMaxResults(1).getResultList().isEmpty();
        return existing ? EntitlementState.INACTIVE : EntitlementState.NOT_PURCHASED;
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

    private void finish(EmailVerification.Reservation reservation, boolean committed) {
        try {
            verification.finish(reservation, committed);
        } catch (RuntimeException error) {
            // 가입 확인 토큰은 예약 상태로 만료될 때까지 재사용할 수 없으며, 계정 중복은 MySQL 고유 제약으로 차단한다.
            log.warn("Could not finalize signup verification type={}", error.getClass().getSimpleName());
        }
    }
}
