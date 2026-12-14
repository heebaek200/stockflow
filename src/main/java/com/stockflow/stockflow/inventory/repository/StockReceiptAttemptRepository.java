package com.stockflow.stockflow.inventory.repository;

import com.stockflow.stockflow.inventory.entity.StockReceiptAttempt.Key;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 실입고 트랜잭션에서 요청 키를 선점하고, 이미 커밋된 결과를 읽는다. */
@Repository
@RequiredArgsConstructor
public class StockReceiptAttemptRepository {
    private final JdbcTemplate jdbc;

    /**
     * 새 키는 삽입하고, 기존 키는 선행 트랜잭션이 끝난 뒤 잠금 조회한다.
     * JPA의 조회 후 삽입만으로는 존재하지 않는 키 경합을 막을 수 없으므로 MySQL의 원자적 upsert를 사용한다.
     */
    public StoredAttempt lock(Key key, byte[] requestHash) {
        jdbc.update("""
                INSERT INTO stock_receipt_request (store_id, actor_type, actor_account_id, request_key, request_hash)
                VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE request_key = stock_receipt_request.request_key
                """, key.storeId(), key.actorType(), key.actorAccountId(), key.requestKey(), requestHash);

        // REPEATABLE READ에서 인가 조회가 먼저 실행됐어도 현재 커밋된 응답을 읽는다.
        return jdbc.queryForObject("""
                SELECT request_hash, response_body
                FROM stock_receipt_request
                WHERE store_id = ? AND actor_type = ? AND actor_account_id = ? AND request_key = ?
                FOR UPDATE
                """, (row, rowNumber) -> new StoredAttempt(row.getBytes("request_hash"), row.getString("response_body")),
                key.storeId(), key.actorType(), key.actorAccountId(), key.requestKey());
    }

    /** 입고와 재고 변경이 커밋될 때 재시도에 사용할 최초 응답도 함께 남긴다. */
    public void complete(Key key, long receiptId, String responseBody) {
        int updated = jdbc.update("""
                UPDATE stock_receipt_request SET receipt_id = ?, response_body = ?
                WHERE store_id = ? AND actor_type = ? AND actor_account_id = ? AND request_key = ?
                """, receiptId, responseBody, key.storeId(), key.actorType(), key.actorAccountId(), key.requestKey());
        if (updated != 1) {
            throw new IllegalStateException("실입고 요청 결과를 기록하지 못했습니다.");
        }
    }

    /** 처음 제출한 내용의 비교값과 최초 성공 응답이다. */
    public record StoredAttempt(byte[] requestHash, String responseBody) {}
}
