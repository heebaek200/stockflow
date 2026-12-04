package com.stockflow.stockflow.store.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.Test;

/** 점포 생성의 첫 결제 전 허용과 이용권·역할 차단을 검증한다. */
class StoreServiceTests {

    private static final long OWNER_ID = 51L;
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-04T00:00:00Z"), ZoneOffset.UTC);

    private final StoreRepository stores = mock(StoreRepository.class);
    private final OwnerRepository owners = mock(OwnerRepository.class);
    private final EntitlementRepository entitlements = mock(EntitlementRepository.class);
    private final StoreService service = new StoreService(stores, owners, entitlements, CLOCK);

    @Test
    void createsStoreForOwnerBeforeFirstEntitlement() {
        Owner owner = Owner.directSignup("first-store@example.test", "점주", "hash");
        when(owners.findById(OWNER_ID)).thenReturn(Optional.of(owner));
        when(entitlements.existsByOwnerId(OWNER_ID)).thenReturn(false);
        when(stores.save(any(Store.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Store created = service.create(new AccountPrincipal(OWNER_ID, AccountRole.OWNER, "session"),
                new StoreRequest("첫 매장", "seoul-gangnam", "MEDIUM", "SMALL"));

        assertThat(created.getOwner()).isSameAs(owner);
        assertThat(created.getName()).isEqualTo("첫 매장");
        assertThat(created.getAreaCode()).isEqualTo("seoul-gangnam");
        assertThat(created.getSalesBand()).isEqualTo("MEDIUM");
        assertThat(created.getSizeBand()).isEqualTo("SMALL");
    }

    @Test
    void rejectsOwnerWithExpiredEntitlements() {
        givenExpiredEntitlement();

        assertThatThrownBy(() -> service.create(new AccountPrincipal(OWNER_ID, AccountRole.OWNER, "session"),
                new StoreRequest("새 매장", null, null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).code())
                .isEqualTo(ErrorCode.ENTITLEMENT_REQUIRED);
    }

    @Test
    void expiredOwnerCanStillReadExistingStoreDetails() {
        givenExpiredEntitlement();
        Store existing = store("기존 매장");
        when(stores.findByIdAndOwnerId(70L, OWNER_ID)).thenReturn(Optional.of(existing));

        assertThat(service.get(ownerPrincipal(), 70L)).isSameAs(existing);
    }

    @Test
    void rejectsUpdatingExistingStoreForExpiredOwnerWithoutChangingIt() {
        givenExpiredEntitlement();
        Store existing = store("기존 매장");
        when(stores.findByIdAndOwnerId(70L, OWNER_ID)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.update(ownerPrincipal(), 70L,
                new StoreRequest("변경 요청", "new-area", "HIGH", "LARGE")))
                .isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).code())
                .isEqualTo(ErrorCode.ENTITLEMENT_REQUIRED);
        assertThat(existing.getName()).isEqualTo("기존 매장");
        assertThat(existing.getAreaCode()).isNull();
    }

    @Test
    void rejectsStaffStoreCreation() {
        assertThatThrownBy(() -> service.create(new AccountPrincipal(OWNER_ID, AccountRole.STAFF, "session"),
                new StoreRequest("점원 매장", null, null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).code())
                .isEqualTo(ErrorCode.ACCESS_DENIED);
    }

    @Test
    void listsOnlyOwnerStoresUsingRequestedPage() {
        Store newest = store("최신 매장");
        Store older = store("이전 매장");
        PageRequest request = PageRequest.of(1, 2);
        Page<Store> expected = new PageImpl<>(List.of(newest, older), request, 4);
        when(stores.findAllByOwnerIdOrderByCreatedAtDescIdDesc(OWNER_ID, request)).thenReturn(expected);

        Page<Store> result = service.list(ownerPrincipal(), 1, 2);

        assertThat(result.getContent()).extracting(Store::getName).containsExactly("최신 매장", "이전 매장");
        assertThat(result.getTotalElements()).isEqualTo(4);
        assertThat(result.getNumber()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(2);
    }

    @Test
    void returnsOwnedStoreDetails() {
        Store expected = store("내 매장");
        when(stores.findByIdAndOwnerId(70L, OWNER_ID)).thenReturn(Optional.of(expected));

        assertThat(service.get(ownerPrincipal(), 70L)).isSameAs(expected);
    }

    @Test
    void hidesForeignStoreWhenReadingDetails() {
        when(stores.findByIdAndOwnerId(70L, OWNER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(ownerPrincipal(), 70L))
                .isInstanceOf(BusinessException.class)
                .extracting(error -> ((BusinessException) error).code())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void updatesOnlyBasicFieldsOfOwnedStoreBeforeFirstEntitlement() {
        Store existing = store("기존 이름");
        var ownerBefore = existing.getOwner();
        var alertTimeBefore = existing.getStockAlertTime();
        var headerAlertBefore = existing.getStockHeaderEnabled();
        var emailAlertBefore = existing.getStockEmailEnabled();
        when(entitlements.existsByOwnerId(OWNER_ID)).thenReturn(false);
        when(stores.findByIdAndOwnerId(70L, OWNER_ID)).thenReturn(Optional.of(existing));

        Store updated = service.update(ownerPrincipal(), 70L,
                new StoreRequest("변경 이름", "busan-haeundae", "HIGH", "LARGE"));

        assertThat(updated).isSameAs(existing);
        assertThat(updated.getName()).isEqualTo("변경 이름");
        assertThat(updated.getAreaCode()).isEqualTo("busan-haeundae");
        assertThat(updated.getSalesBand()).isEqualTo("HIGH");
        assertThat(updated.getSizeBand()).isEqualTo("LARGE");
        assertThat(updated.getOwner()).isSameAs(ownerBefore);
        assertThat(updated.getStockAlertTime()).isEqualTo(alertTimeBefore);
        assertThat(updated.getStockHeaderEnabled()).isEqualTo(headerAlertBefore);
        assertThat(updated.getStockEmailEnabled()).isEqualTo(emailAlertBefore);
    }

    private AccountPrincipal ownerPrincipal() {
        return new AccountPrincipal(OWNER_ID, AccountRole.OWNER, "session");
    }

    private void givenExpiredEntitlement() {
        var now = CLOCK.instant().atZone(ZoneOffset.UTC).toLocalDateTime();
        when(entitlements.existsByOwnerId(OWNER_ID)).thenReturn(true);
        when(entitlements.existsByOwnerIdAndStartsAtLessThanEqualAndExpiresAtAfter(OWNER_ID, now, now))
                .thenReturn(false);
    }

    private Store store(String name) {
        return Store.create(Owner.directSignup("store@example.test", "점주", "hash"), name,
                null, null, null);
    }
}
