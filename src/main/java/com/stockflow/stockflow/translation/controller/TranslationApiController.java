package com.stockflow.stockflow.translation.controller;

import com.stockflow.stockflow._core.error.*;
import com.stockflow.stockflow._core.validation.JsonInput;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.translation.dto.*;
import com.stockflow.stockflow.translation.service.TranslationService;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.core.*;
import tools.jackson.databind.*;

/** 원문과 승인 플래그를 받지 않는 비활동 번역 API다. */
@RestController
@RequestMapping(path="/api/translations",produces=MediaType.APPLICATION_JSON_VALUE)
public class TranslationApiController {
    private final TranslationService service;
    private final ObjectReader reader;
    public TranslationApiController(TranslationService service,ObjectMapper mapper) {
        this.service=service; this.reader=mapper.readerFor(JsonNode.class).with(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }
    @PostMapping(consumes=MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<TranslationResponse>> request(@AuthenticationPrincipal AccountPrincipal p,@RequestBody String body) {
        JsonNode json;
        try { json=reader.readValue(body); } catch(JacksonException invalid) { throw new BusinessException(ErrorCode.INVALID_REQUEST); }
        return response(service.request(p,TranslationRequest.parse(json)));
    }
    @GetMapping("/{translationId}")
    public ResponseEntity<ApiResponse<TranslationResponse.Item>> get(@AuthenticationPrincipal AccountPrincipal p,@PathVariable long translationId) {
        if(translationId<=0) throw new InvalidFieldException("translationId",FieldErrorCode.OUT_OF_RANGE,"번역 작업을 확인해 주세요.");
        return response(service.get(p,translationId));
    }
    private static <T> ResponseEntity<ApiResponse<T>> response(T data) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"no-store").body(ApiResponse.success(200,data));
    }
}
