package com.stockflow.stockflow.store.repository;

import com.stockflow.stockflow.account.OwnerFixture;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockflow.stockflow.store.entity.Store;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** 점포 저장소가 점주 소유 범위와 결정적인 최신순 페이지를 적용하는지 검증한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("ci")
@EnabledIfEnvironmentVariable(named = "RUN_FOUNDATION_INTEGRATION", matches = "true")
class StoreRepositoryTests {

    @Autowired
    private StoreRepository stores;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void findsStoreOnlyForItsOwner() {
        long ownerA = insertOwner("store-owner-a@example.test");
        long ownerB = insertOwner("store-owner-b@example.test");
        long storeId = insertStore(ownerA, "A 매장", LocalDateTime.parse("2026-12-01T09:00:00"));

        assertThat(stores.findByIdAndOwnerId(storeId, ownerA))
                .map(Store::getName)
                .contains("A 매장");
        assertThat(stores.findByIdAndOwnerId(storeId, ownerB)).isEmpty();
    }

    @Test
    void returnsOnlyOwnersStoresInNewestFirstOrderWithStableTieBreak() {
        long ownerA = insertOwner("page-owner-a@example.test");
        long ownerB = insertOwner("page-owner-b@example.test");
        LocalDateTime newest = LocalDateTime.parse("2026-12-03T09:00:00");
        long olderId = insertStore(ownerA, "오래된 매장", LocalDateTime.parse("2026-12-01T09:00:00"));
        long firstNewestId = insertStore(ownerA, "최신 매장 1", newest);
        long secondNewestId = insertStore(ownerA, "최신 매장 2", newest);
        insertStore(ownerB, "다른 점주 매장", LocalDateTime.parse("2026-12-04T09:00:00"));

        Page<Store> page = stores.findAllByOwnerIdOrderByCreatedAtDescIdDesc(ownerA, PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(Store::getId)
                .containsExactly(secondNewestId, firstNewestId, olderId);
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getNumber()).isZero();
        assertThat(page.getSize()).isEqualTo(10);
    }

    private long insertOwner(String email) {
        LocalDateTime now = LocalDateTime.parse("2026-12-04T00:00:00");
        jdbc.update("""
                INSERT INTO owner (id, email, signup_method, password_hash, display_name, created_at, updated_at)
                VALUES (?, ?, 'EMAIL', 'test-hash', '테스트 점주', ?, ?)
                """, OwnerFixture.nextId(jdbc), email, now, now);
        return jdbc.queryForObject("SELECT id FROM owner WHERE email = ?", Long.class, email);
    }

    private long insertStore(long ownerId, String name, LocalDateTime createdAt) {
        jdbc.update("""
                INSERT INTO store (owner_id, name, created_at, updated_at)
                VALUES (?, ?, ?, ?)
                """, ownerId, name, createdAt, createdAt);
        return jdbc.queryForObject("SELECT id FROM store WHERE owner_id = ? AND name = ?", Long.class, ownerId, name);
    }
}
