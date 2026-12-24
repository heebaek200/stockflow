package com.stockflow.stockflow.store.service;


import com.stockflow.stockflow._core.pagination.PaginationRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.service.EntitlementAccessService;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.dto.StoreResponse;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import com.stockflow.stockflow.store.repository.StoreOnboardingStepRepository;
import com.stockflow.stockflow.store.repository.StoreRepository;
import java.time.LocalTime;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.junit.jupiter.api.Test;

/** 점포 생성의 첫 결제 전 허용과 이용권·역할 차단을 검증한다. */
class StoreServiceTests {

    private static final long OWNER_ID = 51L;
    private final StoreRepository stores = mock(StoreRepository.class);
    private final StoreOnboardingStepRepository onboardingSteps = mock(StoreOnboardingStepRepository.class);
    private final OwnerRepository owners = mock(OwnerRepository.class);
    private final EntitlementAccessService entitlements = mock(EntitlementAccessService.class);
    private final StoreService service = new StoreService(
            stores, new OwnedStoreAccess(stores), onboardingSteps, owners, entitlements, Clock.systemUTC());

    @Test
    void createsStoreForOwnerBeforeFirstEntitlement() {
        Owner owner = Owner.directSignup("first-store@example.test", "점주", "hash");
        when(owners.findById(OWNER_ID)).thenReturn(Optional.of(owner));
        when(stores.save(any(Store.class))).thenAnswer(invocation -> {
            Store store = invocation.getArgument(0);
            ReflectionTestUtils.setField(store, "id", 100L);
            return store;
        });
        when(onboardingSteps.findByStore_IdAndStepCode(anyLong(), any())).thenReturn(Optional.empty());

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
        when(stores.findLockedByIdAndOwnerId(70L, OWNER_ID)).thenReturn(Optional.of(existing));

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
        ReflectionTestUtils.setField(newest, "id", 72L);
        ReflectionTestUtils.setField(older, "id", 71L);
        var eligible = mock(StoreRepository.DeletionCheck.class);
        when(eligible.getStoreId()).thenReturn(72L);
        var blocked = mock(StoreRepository.DeletionCheck.class);
        when(blocked.getReason()).thenReturn("품목");
        when(stores.checkDeletion(List.of(72L, 71L))).thenReturn(List.of(blocked, eligible));
        PageRequest request = PageRequest.of(1, 2);
        Page<Store> expected = new PageImpl<>(List.of(newest, older), request, 4);
        when(stores.findAllByOwnerIdOrderByCreatedAtDescIdDesc(OWNER_ID, request)).thenReturn(expected);

        Page<StoreResponse> result = service.list(ownerPrincipal(), new PaginationRequest("1", "2"));

        assertThat(result.getContent()).extracting(StoreResponse::name).containsExactly("최신 매장", "이전 매장");
        assertThat(result.getContent()).extracting(StoreResponse::deletable).containsExactly(true, false);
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
        long storeId = 70L;
        Store existing = store("기존 이름");
        ReflectionTestUtils.setField(existing, "id", storeId);
        Owner ownerBefore = existing.getOwner();
        LocalTime alertTimeBefore = existing.getStockAlertTime();
        Boolean headerAlertBefore = existing.getStockHeaderEnabled();
        Boolean emailAlertBefore = existing.getStockEmailEnabled();
        when(stores.findLockedByIdAndOwnerId(storeId, OWNER_ID)).thenReturn(Optional.of(existing));
        when(onboardingSteps.findByStore_IdAndStepCode(storeId, OnboardingStepCode.STORE_REGISTRATION))
                .thenReturn(Optional.empty());

        when(stores.checkDeletion(List.of(storeId))).thenReturn(List.of(mock(StoreRepository.DeletionCheck.class)));
        StoreResponse response = service.update(ownerPrincipal(), storeId,
                new StoreRequest("변경 이름", "busan-haeundae", "HIGH", "LARGE"));

        assertThat(response.deletable()).isTrue();
        assertThat(response.name()).isEqualTo("변경 이름");
        assertThat(existing.getName()).isEqualTo("변경 이름");
        assertThat(existing.getAreaCode()).isEqualTo("busan-haeundae");
        assertThat(existing.getSalesBand()).isEqualTo("HIGH");
        assertThat(existing.getSizeBand()).isEqualTo("LARGE");
        assertThat(existing.getOwner()).isSameAs(ownerBefore);
        assertThat(existing.getStockAlertTime()).isEqualTo(alertTimeBefore);
        assertThat(existing.getStockHeaderEnabled()).isEqualTo(headerAlertBefore);
        assertThat(existing.getStockEmailEnabled()).isEqualTo(emailAlertBefore);
    }

    private AccountPrincipal ownerPrincipal() {
        return new AccountPrincipal(OWNER_ID, AccountRole.OWNER, "session");
    }

    private void givenExpiredEntitlement() {
        doThrow(new BusinessException(ErrorCode.ENTITLEMENT_REQUIRED))
                .when(entitlements).requireInitialSetupAccess(OWNER_ID);
    }

    private Store store(String name) {
        return Store.create(Owner.directSignup("store@example.test", "점주", "hash"), name,
                null, null, null);
    }
}
