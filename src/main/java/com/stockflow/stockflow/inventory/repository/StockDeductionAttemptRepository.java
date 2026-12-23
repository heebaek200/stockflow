package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockDeductionAttempt.Key;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 판매·출고 요청 키를 선점하고 최초 성공 응답을 관리한다. */
@Repository
@RequiredArgsConstructor
public class StockDeductionAttemptRepository implements StockAttemptRepository<Key> {

    private final JdbcTemplate jdbc;

    @Override
    public StoredAttempt lock(Key key, byte[] requestHash) {

        // 신규 요청은 키를 등록하고 기존 요청은 최초 비교값을 유지한다.
        // 동일 키가 동시에 제출되면 선행 트랜잭션의 결과를 기다린다.
        jdbc.update("""
                INSERT INTO stock_deduction_request
                    (store_id, actor_type, actor_account_id, api_type, request_key, request_hash)
                VALUES (?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE request_key = stock_deduction_request.request_key
                """, key.storeId(), key.actorType(), key.actorAccountId(),
                key.apiType(), key.requestKey(), requestHash);

        // 현재 커밋된 요청 정보를 잠금 조회한다.
        // 점포·작업자·API가 다른 요청의 응답은 조회하지 않는다.
        return jdbc.queryForObject("""
                SELECT request_hash, response_body
                FROM stock_deduction_request
                WHERE store_id = ? AND actor_type = ? AND actor_account_id = ?
                  AND api_type = ? AND request_key = ?
                FOR UPDATE
                """, (row, rowNumber) -> new StoredAttempt(
                        row.getBytes("request_hash"),
                        row.getString("response_body")),
                key.storeId(), key.actorType(), key.actorAccountId(),
                key.apiType(), key.requestKey());
    }

    @Override
    public void complete(Key key, long movementId, String responseBody) {

        // 재고 차감과 변동 이력이 성공하면 최초 응답을 함께 저장한다.
        int updated = jdbc.update("""
                UPDATE stock_deduction_request
                SET movement_id = ?, response_body = ?
                WHERE store_id = ? AND actor_type = ? AND actor_account_id = ?
                  AND api_type = ? AND request_key = ?
                  AND movement_id IS NULL AND response_body IS NULL
                """, movementId, responseBody, key.storeId(), key.actorType(),
                key.actorAccountId(), key.apiType(), key.requestKey());

        // 응답 저장에 실패하면 재고와 변동 이력까지 롤백한다.
        if (updated != 1) {
            throw new IllegalStateException("판매·출고 요청 결과를 기록하지 못했습니다.");
        }
    }
}