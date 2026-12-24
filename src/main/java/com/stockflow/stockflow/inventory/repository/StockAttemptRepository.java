package com.stockflow.stockflow.inventory.repository;

/**
 * 재고 변경 요청의 중복 처리를 방지하기 위한 공통 저장 계약이다.
 * 실입고와 판매·출고는 각자의 복합 키와 저장 테이블을 사용한다.
 */
public interface StockAttemptRepository<K> {

    /**
     * 요청 키를 선점하고 기존 요청의 비교값과 성공 응답을 조회한다.
     * 같은 키의 동시 요청은 선행 트랜잭션이 종료될 때까지 대기한다.
     */
    StoredAttempt lock(K key, byte[] requestHash);

    /**
     * 최초 성공한 업무 기록 ID와 응답을 저장한다.
     * 재고 변경과 동일한 트랜잭션에서 호출한다.
     */
    void complete(K key, long resultId, String responseBody);

    /** 최초 요청의 본문 비교값과 성공 응답을 보관한다. */
    record StoredAttempt(byte[] requestHash, String responseBody) {}
}