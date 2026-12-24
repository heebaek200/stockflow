package com.stockflow.stockflow.account.service;


import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.entity.OwnerSocialIdentity;
import com.stockflow.stockflow.account.enums.SignupMethod;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.repository.OwnerSocialIdentityRepository;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.social.SocialFlows;
import com.stockflow.stockflow.account.security.social.SocialProfile;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** 검증된 외부 식별자로 독립 점주를 조회·생성하고 기존 Redis 로그인을 연결한다. */
@Service
public class SocialAccounts {
    private final OwnerRepository owners;
    private final OwnerSocialIdentityRepository identities;
    private final TransactionTemplate transactions;
    private final LoginSessions sessions;
    private final SocialFlows flows;
    private final EmailVerification verification;

    public SocialAccounts(OwnerRepository owners, OwnerSocialIdentityRepository identities, TransactionTemplate transactions,
            LoginSessions sessions, SocialFlows flows, EmailVerification verification) {
        this.owners = owners; this.identities = identities; this.transactions = transactions;
        this.sessions = sessions; this.flows = flows; this.verification = verification;
    }

    /** 이메일 없는 신규 사용자만 가입 확인으로 넘기고 기존 사용자의 이메일은 변경하지 않는다. */
    public LoginSessions.Login login(SocialProfile profile, SocialFlows.Context context) {
        return authenticate(profile, context, null);
    }

    public Completed complete(String cookie, String email, String proof) {
        SocialFlows.Reservation pending = flows.reserve(cookie);
        EmailVerification.Reservation reservedProof = null;
        try {
            reservedProof = verification.reserve(proof, email);
            SocialProfile profile = pending.profile();
            SocialProfile confirmed = new SocialProfile(profile.provider(), profile.subject(), email, profile.name());
            if (confirmed.email() == null) throw new BusinessException(ErrorCode.EMAIL_VERIFICATION_INVALID);
            LoginSessions.Login login = authenticate(confirmed, pending.context(), pending.id());
            finishProof(reservedProof, true);
            return new Completed(login, pending.context());
        } catch (BusinessException | DataIntegrityViolationException error) {
            if (reservedProof != null) finishProof(reservedProof, false);
            flows.release(pending);
            throw error;
        }
        // 그 밖의 장애는 DB 결과가 불확실할 수 있으므로 예약을 유지한다.
    }

    private LoginSessions.Login authenticate(SocialProfile profile, SocialFlows.Context context, String reservation) {
        try { return transaction(profile, context, reservation); }
        catch (DataIntegrityViolationException error) {
            // 외부 식별자 동시 삽입에 실패한 트랜잭션은 점주까지 롤백한 뒤 다시 조회한다.
            if (identities.findByProviderCodeAndProviderSubject(profile.provider(), profile.subject()).isEmpty()) throw error;
            return transaction(profile, context, reservation);
        }
    }

    private LoginSessions.Login transaction(SocialProfile profile, SocialFlows.Context context, String reservation) {
        AtomicReference<LoginSessions.Login> createdLogin = new AtomicReference<>();
        try {
            return transactions.execute(status -> {
                if (!flows.current(context, reservation == null ? "callback" : "reserved")) throw invalid();
                Optional<OwnerSocialIdentity> identity = identities.findByProviderCodeAndProviderSubject(profile.provider(), profile.subject());
                Owner owner;
                if (identity.isPresent()) owner = identity.get().getOwner();
                else {
                    if (profile.email() == null) return null;
                    owner = owners.saveAndFlush(Owner.socialSignup(profile.email(), profile.name(), SignupMethod.valueOf(profile.provider().name())));
                    identities.saveAndFlush(OwnerSocialIdentity.create(owner, profile.provider(), profile.subject()));
                }
                LoginSessions.Login login = sessions.start(owner.getId(), AccountRole.OWNER, owner.getAccountUuid(), owner.getAuthVersion());
                createdLogin.set(login);
                if (!flows.finish(context, reservation)) throw invalid();
                return login;
            });
        } catch (RuntimeException error) {
            if (createdLogin.get() != null) revoke(createdLogin.get());
            throw error;
        }
    }

    /** DB 커밋 이후 새 인증 시작이 우선한 경우 반환하지 않을 로그인을 무효화한다. */
    public void revoke(LoginSessions.Login login) {
        try { sessions.revoke(login.principal()); }
        catch (RuntimeException error) { LoggerFactory.getLogger(SocialAccounts.class).warn("Social login cleanup unavailable type={}", error.getClass().getSimpleName()); }
    }

    private void finishProof(EmailVerification.Reservation proof, boolean committed) {
        try { verification.finish(proof, committed); }
        catch (RuntimeException error) { LoggerFactory.getLogger(SocialAccounts.class).warn("Social proof completion unavailable type={}", error.getClass().getSimpleName()); }
    }

    private static BusinessException invalid() { return new BusinessException(ErrorCode.UNAUTHENTICATED); }
    public record Completed(LoginSessions.Login login, SocialFlows.Context context) {}
}
