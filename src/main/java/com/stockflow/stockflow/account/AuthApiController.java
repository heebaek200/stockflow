package com.stockflow.stockflow.account;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes the email verification and JWT authentication contract. */
@RestController
@RequestMapping(path = "/api/auth", produces = MediaType.APPLICATION_JSON_VALUE)
public class AuthApiController {
    private static final String COOKIE = "stockflow_refresh";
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

    /** Requests a verification email and returns its tracking identifier. */
    @PostMapping("/owners/email-verifications")
    public ResponseEntity<ApiResponse<VerificationId>> send(@Valid @RequestBody EmailRequest request) {
        return response(202, new VerificationId(verification.send(request.email())));
    }

    /** Confirms a challenge and returns the one-time signup proof. */
    @PostMapping("/owners/email-verifications/{verificationId}/confirm")
    public ResponseEntity<ApiResponse<VerificationToken>> confirm(@PathVariable String verificationId,
            @Valid @RequestBody CodeRequest request) {
        return response(200, new VerificationToken(verification.confirm(verificationId, request.code())));
    }

    /** Creates an owner account from a valid proof. */
    @PostMapping("/owners/signup")
    public ResponseEntity<ApiResponse<AccountId>> signup(@Valid @RequestBody SignupRequest request) {
        return response(201, new AccountId(accounts.signup(request.email(), request.displayName(),
                request.password(), request.verificationToken())));
    }

    /** Starts an owner login and sends the refresh cookie. */
    @PostMapping("/owners/login")
    public ResponseEntity<ApiResponse<AccessTokens.TokenResponse>> ownerLogin(@Valid @RequestBody OwnerLogin request) {
        return login(accounts.loginOwner(request.email(), request.password()));
    }

    /** Starts a staff login and sends the refresh cookie. */
    @PostMapping("/staff/login")
    public ResponseEntity<ApiResponse<AccessTokens.TokenResponse>> staffLogin(@Valid @RequestBody StaffLogin request) {
        return login(accounts.loginStaff(request.loginId(), request.password()));
    }

    /** Reads current account permissions and the entitlement state. */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<AccountService.CurrentAccount>> me(@AuthenticationPrincipal AccountPrincipal principal) {
        return response(200, accounts.current(principal));
    }

    /** Rotates the incoming refresh cookie after checking the origin. */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AccessTokens.TokenResponse>> refresh(
            @RequestHeader(name = HttpHeaders.ORIGIN, required = false) String requestOrigin,
            @CookieValue(name = COOKIE, required = false) String value) {
        requireSameOrigin(requestOrigin);
        return login(sessions.rotate(value));
    }

    /** Revokes the current login through a valid access token or refresh cookie. */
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
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", 0).toString()).build();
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

    private ResponseEntity<ApiResponse<AccessTokens.TokenResponse>> login(LoginSessions.Login login) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, cookie(login.refreshCookie(), login.maxAgeSeconds()).toString())
                .body(ApiResponse.success(200, tokens.issue(login.principal())));
    }

    private static ResponseCookie cookie(String value, long seconds) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(true).path("/api/auth")
                .sameSite("Strict").maxAge(Duration.ofSeconds(seconds)).build();
    }

    private static <T> ResponseEntity<ApiResponse<T>> response(int status, T payload) {
        return ResponseEntity.status(status).body(ApiResponse.success(status, payload));
    }

    /** Email address for a verification challenge. */
    public record EmailRequest(@NotBlank @Email @Size(max = 254) String email) {}
    /** The numeric code received through email. */
    public record CodeRequest(@NotBlank @Pattern(regexp = "[0-9]{6}") String code) {}
    /** The inputs needed to create a verified owner. */
    public record SignupRequest(@NotBlank @Email @Size(max = 254) String email,
                                @NotBlank @Size(max = 100) String displayName,
                                @NotBlank @Size(max = 72) String password,
                                @NotBlank @Size(max = 101) String verificationToken) {}
    /** Credentials for a direct owner login. */
    public record OwnerLogin(@NotBlank @Email @Size(max = 254) String email,
                             @NotBlank @Size(max = 72) String password) {}
    /** Staff credentials issued through an owner. */
    public record StaffLogin(@NotBlank @Size(max = 64) String loginId,
                             @NotBlank @Size(max = 72) String password) {}
    /** The current login or signup account ID. */
    public record AccountId(long accountId) {}
    /** The identifier of the accepted email challenge. */
    public record VerificationId(String verificationId) {}
    /** The one-time proof associated with the verified address. */
    public record VerificationToken(String verificationToken) {}
}
