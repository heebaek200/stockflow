package com.stockflow.stockflow.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.inventory.dto.InventoryResponse.Stock;
import com.stockflow.stockflow.inventory.dto.StockReceiptResponse.Created;
import com.stockflow.stockflow.inventory.entity.StockReceiptAttempt.Key;
import com.stockflow.stockflow.inventory.enums.InventoryUnit;
import com.stockflow.stockflow.inventory.repository.StockAttemptRepository.StoredAttempt;
import com.stockflow.stockflow.inventory.repository.StockReceiptAttemptRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.Test;

/** 재고 업무 실행과 최초 응답 재사용을 구분한다. 실제 잠금과 롤백은 DB 통합 테스트에서 검증한다. */
class StockAttemptServiceTest {

    private static final Key KEY = new Key(1, "OWNER", 2, "a52113a8-0354-4194-b656-dfe26a12be29");
    private static final String BODY = "2026-12-08T00:30:00Z|7:3";
    private static final Created RESULT = new Created(42, List.of(new Stock(7, 3, InventoryUnit.EA, 1)));
    private final StockReceiptAttemptRepository repository = mock(StockReceiptAttemptRepository.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final StockAttemptService service = new StockAttemptService(json);

    @Test
    void skipsHashAndRepositoryWithoutKey() {
        Created result = service.execute(repository, null, () -> fail("키 없이 본문 비교"),
                Created.class, Created::id, () -> RESULT);
        assertThat(result).isEqualTo(RESULT);
        verifyNoInteractions(repository);
    }

    @Test
    void storesOnlyTheFirstSuccessfulResponse() throws Exception {
        byte[] hash = receiptHash();
        when(repository.lock(KEY, hash)).thenReturn(new StoredAttempt(hash, null));
        Created result = service.execute(repository, KEY, () -> BODY, Created.class, Created::id, () -> RESULT);
        assertThat(result).isEqualTo(RESULT);
        verify(repository).lock(KEY, hash);
        verify(repository).complete(KEY, RESULT.id(), json.writeValueAsString(RESULT));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void restoresPreviouslyStoredReceiptWithoutApplyingItAgain() throws Exception {
        byte[] hash = receiptHash();
        String original = """
                {"id":42,"stocks":[{"itemId":7,"quantity":3,"unit":"EA","version":1}]}
                """;
        when(repository.lock(KEY, hash)).thenReturn(new StoredAttempt(hash, original));
        Created result = service.execute(repository, KEY, () -> BODY, Created.class, Created::id,
                () -> fail("기존 입고 재실행"));
        assertThat(result).isEqualTo(RESULT);
        verify(repository).lock(KEY, hash);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void rejectsChangedBodyBeforeReturningStoredResponse() throws Exception {
        byte[] hash = receiptHash();
        when(repository.lock(KEY, hash)).thenReturn(new StoredAttempt(new byte[32], json.writeValueAsString(RESULT)));
        BusinessException error = assertThrows(BusinessException.class, () ->
                service.execute(repository, KEY, () -> BODY, Created.class, Created::id, () -> fail("충돌 요청 실행")));
        assertThat(error.code()).isEqualTo(ErrorCode.CONFLICT);
        verify(repository).lock(KEY, hash);
        verifyNoMoreInteractions(repository);
    }

    @Test
    void doesNotCompleteFailedAction() throws Exception {
        byte[] hash = receiptHash();
        when(repository.lock(KEY, hash)).thenReturn(new StoredAttempt(hash, null));
        BusinessException failure = new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        assertThat(assertThrows(BusinessException.class, () ->
                service.execute(repository, KEY, () -> BODY, Created.class, Created::id, () -> {
                    throw failure;
                }))).isSameAs(failure);
        verify(repository).lock(KEY, hash);
        verifyNoMoreInteractions(repository);
    }

    /** 기존 실입고 비교값은 UTC 시각과 입력 순서의 품목·수량 문자열을 UTF-8로 해시한다. */
    private static byte[] receiptHash() throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(BODY.getBytes(StandardCharsets.UTF_8));
    }
}
