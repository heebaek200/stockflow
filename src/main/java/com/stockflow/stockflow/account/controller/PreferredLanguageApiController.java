package com.stockflow.stockflow.account.controller;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.service.AccountService;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.*;

/** 공통 인증을 통과한 본인 계정의 선호 언어 변경 API다. 조회는 기존 auth/me를 사용한다. */
@RestController
@RequestMapping(path="/api/auth/me/preferred-language", produces=MediaType.APPLICATION_JSON_VALUE)
public class PreferredLanguageApiController {
    private final AccountService accounts;
    private final ObjectReader reader;

    public PreferredLanguageApiController(AccountService accounts, ObjectMapper mapper) {
        this.accounts=accounts;
        this.reader=mapper.readerFor(JsonNode.class).with(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    @PutMapping(consumes=MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<PreferredLanguageResponse> change(@AuthenticationPrincipal AccountPrincipal principal,
            @RequestBody String body) {
        JsonNode request;
        try {
            request=reader.readValue(body);
        } catch (JacksonException invalid) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (request==null || !request.isObject() || request.properties().stream()
                .anyMatch(entry -> !entry.getKey().equals("preferredLanguage"))) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        JsonNode language=request.path("preferredLanguage");
        if (!language.isMissingNode() && !language.isNull() && !language.isTextual()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        String changed=accounts.changePreferredLanguage(principal, language.isTextual() ? language.asText() : null);
        return ApiResponse.success(200,new PreferredLanguageResponse(changed));
    }

    public record PreferredLanguageResponse(String preferredLanguage) {}
}
