package com.stockflow.stockflow.account.controller;

import com.stockflow.stockflow._core.config.AuthSettings;
import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.dto.TokenResponse;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.RefreshCookies;
import com.stockflow.stockflow.account.security.social.SocialCookies;
import com.stockflow.stockflow.account.security.social.SocialFlows;
import com.stockflow.stockflow.account.service.SocialAccounts;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** OAuth 필터의 진입 경로와 이메일 확인 후 가입 완료 계약을 제공한다. */
@RestController
@RequestMapping("/api/auth/social")
public class SocialAuthApiController {
    private final SocialAccounts accounts;
    private final SocialFlows flows;
    private final AccessTokens tokens;
    private final String origin;

    public SocialAuthApiController(SocialAccounts accounts, SocialFlows flows, AccessTokens tokens, AuthSettings settings) {
        this.accounts = accounts; this.flows = flows; this.tokens = tokens; this.origin = settings.origin().toString();
    }

    /** 실제 GET 처리는 보안 필터에서 수행하며 다른 메서드는 MVC의 405 계약을 따른다. */
    @GetMapping({"/{provider}/start", "/{provider}/callback"})
    public void delegated() { throw new BusinessException(ErrorCode.INTERNAL_ERROR); }

    @PostMapping("/complete")
    public ResponseEntity<ApiResponse<TokenResponse>> complete(
            @RequestHeader(name = HttpHeaders.ORIGIN, required = false) String requestOrigin,
            @CookieValue(name = SocialCookies.SIGNUP, required = false) String cookie,
            @Valid @RequestBody CompleteRequest request) {
        if (!origin.equals(requestOrigin)) throw new BusinessException(ErrorCode.ACCESS_DENIED);
        SocialAccounts.Completed completed = accounts.complete(cookie, request.email(), request.verificationToken());
        if (!flows.current(completed.context(), "done")) {
            accounts.revoke(completed.login());
            throw new BusinessException(ErrorCode.UNAUTHENTICATED);
        }
        return ResponseEntity.status(201).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.SET_COOKIE, RefreshCookies.issue(completed.login().refreshCookie()).toString(),
                        SocialCookies.expireSignup().toString())
                .body(ApiResponse.success(201, tokens.issue(completed.login().principal())));
    }

    public record CompleteRequest(@NotBlank @Email @Size(max = 254) String email,
                                  @NotBlank @Size(max = 101) String verificationToken) {}
}
