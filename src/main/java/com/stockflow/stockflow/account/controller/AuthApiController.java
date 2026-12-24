package com.stockflow.stockflow.account.controller;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.dto.CurrentAccount;
import com.stockflow.stockflow.account.dto.TokenResponse;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.RefreshCookies;
import com.stockflow.stockflow.account.service.AccountService;
import com.stockflow.stockflow.account.service.EmailVerification;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 이메일 확인, 직접 가입, JWT 인증을 위한 API를 제공한다. */
@RestController
@RequestMapping(path = "/api/auth", produces = MediaType.APPLICATION_JSON_VALUE)
public class AuthApiController {
    private static final String COOKIE = RefreshCookies.NAME;
    private final AccountService accounts;
    private final EmailVerification verification;
    private final LoginSessions sessions;
    private final AccessTokens tokens;
    private final String origin;

    public AuthApiController(AccountService accounts, EmailVerification verification, LoginSessions sessions,
            AccessTokens tokens, AuthSettings settings) {
        this.accounts = accounts;
        this.verification = verification;
        this.sessions = sessions;
        this.tokens = tokens;
        this.origin = settings.origin().toString();
        if (!"https".equals(settings.origin().getScheme()) || settings.origin().getRawAuthority() == null
                || !settings.origin().getPath().isEmpty() || settings.origin().getQuery() != null
                || settings.origin().getFragment() != null || settings.origin().getUserInfo() != null) {
            throw new IllegalArgumentException("APP_ORIGIN must be an HTTPS origin");
        }
    }

    /** 확인 코드 발송을 요청하고 발송 시도 식별자를 반환한다. */
    @PostMapping("/owners/email-verifications")
    public ResponseEntity<ApiResponse<VerificationId>> send(@Valid @RequestBody EmailRequest request) {
        return response(202, new VerificationId(verification.send(request.email())));
    }

    /** 확인 코드를 검증하고 일회용 가입 확인 토큰을 반환한다. */
    @PostMapping("/owners/email-verifications/{verificationId}/confirm")
    public ResponseEntity<ApiResponse<VerificationToken>> confirm(@PathVariable String verificationId,
            @Valid @RequestBody CodeRequest request) {
        return response(200, new VerificationToken(verification.confirm(verificationId, request.code())));
    }

    /** 유효한 가입 확인 토큰을 검증해 점주 계정을 생성한다. */
    @PostMapping("/owners/signup")
    public ResponseEntity<ApiResponse<AccountId>> signup(@Valid @RequestBody SignupRequest request) {
        return response(201, new AccountId(accounts.signup(request.email(), request.displayName(),
                request.password(), request.verificationToken())));
    }

    /** 점주 로그인을 처리하고 브라우저에 갱신 쿠키를 내려준다. */
    @PostMapping("/owners/login")
    public ResponseEntity<ApiResponse<TokenResponse>> ownerLogin(@Valid @RequestBody OwnerLogin request) {
        return login(accounts.loginOwner(request.email(), request.password()));
    }

    /** 점원 로그인을 처리하고 브라우저에 갱신 쿠키를 내려준다. */
    @PostMapping("/staff/login")
    public ResponseEntity<ApiResponse<TokenResponse>> staffLogin(@Valid @RequestBody StaffLogin request) {
        return login(accounts.loginStaff(request.loginId(), request.password()));
    }

    /** 현재 계정의 권한과 이용권 상태를 조회한다. */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<CurrentAccount>> me(@AuthenticationPrincipal AccountPrincipal principal) {
        return response(200, accounts.current(principal));
    }

    /** 로그인한 점주 본인의 표시 이름을 변경한다. */
    @PutMapping("/owners/me/display-name")
    public ResponseEntity<ApiResponse<DisplayName>> changeOwnerDisplayName(
            @AuthenticationPrincipal AccountPrincipal principal, @Valid @RequestBody DisplayName request) {
        return response(200, new DisplayName(accounts.changeOwnerDisplayName(principal, request.displayName())));
    }

    /** 이메일 가입 점주의 비밀번호를 바꾸고 요청한 브라우저에 새 세션 쿠키를 발급한다. */
    @PutMapping("/owners/me/password")
    public ResponseEntity<Void> changeOwnerPassword(@AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody OwnerPasswordChange request) {
        LoginSessions.Login replacement = accounts.changeOwnerPassword(principal, request.currentPassword(), request.newPassword());
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, RefreshCookies.issue(replacement.refreshCookie()).toString()).build();
    }

    /** 이메일 가입 점주가 현재 비밀번호를 확인하고 탈퇴한 뒤 갱신 쿠키를 제거한다. */
    @PostMapping("/owners/me/withdrawal")
    public ResponseEntity<Void> withdrawOwner(@AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody OwnerWithdrawalRequest request) {
        accounts.withdrawOwner(principal, request.currentPassword(), request.confirmStores());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, RefreshCookies.expire().toString()).build();
    }

    /** 요청 출처를 확인한 뒤 브라우저의 갱신 쿠키를 새 값으로 교체한다. */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<TokenResponse>> refresh(
            @RequestHeader(name = HttpHeaders.ORIGIN, required = false) String requestOrigin,
            @CookieValue(name = COOKIE, required = false) String value) {
        requireSameOrigin(requestOrigin);
        return login(sessions.rotate(value));
    }

    /** 유효한 액세스 토큰 또는 갱신 쿠키로 현재 로그인을 찾아 무효화한다. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestHeader(name = HttpHeaders.ORIGIN, required = false) String requestOrigin,
            @RequestHeader(name = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @CookieValue(name = COOKIE, required = false) String value) {
        requireSameOrigin(requestOrigin);
        AccountPrincipal principal = logoutPrincipal(authorization);
        if (principal == null) {
            sessions.revoke(value);
        } else {
            sessions.revoke(principal);
        }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, RefreshCookies.expire().toString()).build();
    }

    private AccountPrincipal logoutPrincipal(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ") || authorization.length() > 4096) {
            return null;
        }
        try {
            AccountPrincipal principal = tokens.parse(authorization.substring(7));
            return sessions.isActive(principal, false) ? principal : null;
        } catch (JwtException error) {
            return null;
        }
    }

    private void requireSameOrigin(String requestOrigin) {
        if (!origin.equals(requestOrigin)) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    private ResponseEntity<ApiResponse<TokenResponse>> login(LoginSessions.Login login) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, RefreshCookies.issue(login.refreshCookie()).toString())
                .body(ApiResponse.success(200, tokens.issue(login.principal())));
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(int status, T payload) {
        return ResponseEntity.status(status).body(ApiResponse.success(status, payload));
    }

    /** 확인 코드를 받을 이메일 주소를 담는 요청이다. */
    public record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {}
    /** 이메일로 받은 숫자 6자리 확인 코드를 담는 요청이다. */
    public record CodeRequest(@NotBlank @Pattern(regexp = "[0-9]{6}") String code) {}
    /** 확인된 이메일로 점주 계정을 만들 때 필요한 입력값을 담는다. */
    public record SignupRequest(@NotBlank @Email @Size(max = 254) String email,
                                @NotBlank @Size(max = 100) String displayName,
                                @NotBlank @Size(max = 72) String password,
                                @NotBlank @Size(max = 101) String verificationToken) {}
    /** 직접 가입한 점주가 로그인할 때 제출하는 이메일과 비밀번호다. */
    public record OwnerLogin(@NotBlank @Email @Size(max = 254) String email,
                             @NotBlank @Size(max = 72) String password) {}
    /** 점주가 변경할 표시 이름과 저장된 표시 이름을 담는다. */
    public record DisplayName(@NotBlank String displayName) {}
    /** 점주 본인의 현재 비밀번호와 새 비밀번호를 담는다. */
    public record OwnerPasswordChange(@NotBlank @Size(max = 72) String currentPassword,
                                      @NotBlank @Size(max = 72) String newPassword) {}
    /** 탈퇴에 필요한 현재 비밀번호와 운영 중인 점포에 대한 확인을 담는다. */
    public record OwnerWithdrawalRequest(@NotBlank @Size(max = 72) String currentPassword, boolean confirmStores) {}
    /** 점주에게 발급받은 점원 로그인 ID와 비밀번호다. */
    public record StaffLogin(@NotBlank @Size(max = 64) String loginId,
                             @NotBlank @Size(max = 72) String password) {}
    /** 현재 로그인하거나 가입한 계정의 식별자를 담는 응답이다. */
    public record AccountId(long accountId) {}
    /** 발송을 접수한 이메일 확인 요청의 식별자를 담는 응답이다. */
    public record VerificationId(String verificationId) {}
    /** 확인된 이메일 주소에 연결된 일회용 가입 확인 토큰을 담는 응답이다. */
    public record VerificationToken(String verificationToken) {}
}
