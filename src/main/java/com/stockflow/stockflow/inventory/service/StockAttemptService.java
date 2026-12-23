package com.stockflow.stockflow.inventory.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.inventory.repository.StockAttemptRepository;
import com.stockflow.stockflow.inventory.repository.StockAttemptRepository.StoredAttempt;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * 실입고·판매·출고 등록 요청의 멱등 처리를 담당한다.
 * 요청 기록과 재고 변경, 최초 성공 응답을 동일한 트랜잭션에서 관리한다.
 */
@Service
@RequiredArgsConstructor
public class StockAttemptService {

    private final ObjectMapper json;

    /**
     * 기존 요청의 성공 결과를 반환하거나 신규 업무를 한 번 실행한다.
     * 호출자는 현재 점포의 접근 권한과 이용권을 먼저 확인해야 한다.
     *
     * @param repository 업무별 요청 저장소
     * @param key 점포·작업자·업무 범위를 포함한 요청 키
     * @param canonicalBody 기본값과 저장 정밀도를 적용한 비교용 본문
     * @param responseType 최초 성공 응답을 복원할 타입
     * @param resultId 성공 응답에서 업무 기록 ID를 추출하는 함수
     * @param action 신규 요청일 때 실행할 재고 변경 업무
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public <K, R> R execute(
            StockAttemptRepository<K> repository,
            K key,
            Supplier<String> canonicalBody,
            Class<R> responseType,
            ToLongFunction<R> resultId,
            Supplier<R> action) {

        // 요청 키를 생략한 기존 호출은 기존 방식으로 처리한다.
        if (key == null) {
            return action.get();
        }

        // 요청 본문을 비교값으로 변환하고 동일 키의 선행 요청을 확인한다.
        byte[] hash = requestHash(canonicalBody.get());
        StoredAttempt prior = repository.lock(key, hash);

        // 같은 키를 다른 업무 내용에 재사용하는 요청은 거절한다.
        if (!MessageDigest.isEqual(hash, prior.requestHash())) {
            throw new BusinessException(ErrorCode.CONFLICT);
        }

        // 이미 성공한 요청은 재고를 변경하지 않고 당시 응답을 반환한다.
        if (prior.responseBody() != null) {
            return json.readValue(prior.responseBody(), responseType);
        }

        // 신규 요청에 대해서만 실제 재고 변경 업무를 실행한다.
        R created = action.get();

        // 최초 성공 응답 저장에 실패하면 재고와 이력도 함께 롤백된다.
        repository.complete(key, resultId.applyAsLong(created),
                json.writeValueAsString(created));

        return created;
    }

    /** 기존 실입고 요청과 동일한 SHA-256 방식으로 본문 비교값을 생성한다. */
    private static byte[] requestHash(String canonicalBody) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(canonicalBody.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "재고 변경 요청 비교값을 생성하지 못했습니다.", exception);
        }
    }
}