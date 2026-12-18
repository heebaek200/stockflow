package com.stockflow.stockflow.store.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.AccountRole;
import com.stockflow.stockflow.billing.service.EntitlementAccessService;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.dto.StoreOnboardingResponse;
import com.stockflow.stockflow.store.entity.Store;
import com.stockflow.stockflow.store.entity.StoreOnboardingStep;
import com.stockflow.stockflow.store.enums.OnboardingStepCode;
import com.stockflow.stockflow.store.repository.StoreRepository;
import com.stockflow.stockflow.store.repository.StoreOnboardingStepRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포와 첫 설정 조회·변경에 필요한 소유권과 이용권 규칙을 적용한다. */
@RequiredArgsConstructor
@Service
public class StoreService {

    private final StoreRepository storeRepository;
    private final StoreOnboardingStepRepository onboardingSteps;
    private final OwnerRepository ownerRepository;
    private final EntitlementAccessService entitlementAccess;
    private final Clock clock;

    /** 첫 이용권 획득 전이거나 활성 이용권이 있는 점주의 점포를 저장한다. */
    @Transactional
    public Store create(AccountPrincipal principal, StoreRequest request) {
        requireOwner(principal);
        assertStoreSetupAllowed(principal.accountId());
        Owner owner = ownerRepository.findById(principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Store store = Store.create(owner, request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        Store saved = storeRepository.save(store);
        completeStep(saved, OnboardingStepCode.STORE_REGISTRATION);
        return saved;
    }

    /** 점주의 점포만 최신순 페이지로 조회한다. */
    @Transactional(readOnly = true)
    public Page<Store> list(AccountPrincipal principal, PaginationRequest pagination) {
        requireOwner(principal);
        return storeRepository.findAllByOwnerIdOrderByCreatedAtDescIdDesc(principal.accountId(), pagination.toPageRequest());
    }

    /** 점주의 소유 범위에 속한 점포 기본 정보를 조회한다. */
    @Transactional(readOnly = true)
    public Store get(AccountPrincipal principal, long storeId) {
        requireOwner(principal);
        return storeRepository.findByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 점주 소유 점포의 단계별 첫 설정 진행 상태를 계약 순서로 조회한다. */
    @Transactional(readOnly = true)
    public StoreOnboardingResponse getOnboarding(AccountPrincipal principal, long storeId) {
        Store store = get(principal, storeId);
        List<StoreOnboardingStep> savedSteps = onboardingSteps.findAllByStore_Id(store.getId());
        return StoreOnboardingResponse.from(store.getId(), savedSteps);
    }

    /** 소유 점주가 확인한 추천 또는 알림 단계를 최초 완료 처리하고 진행 상태를 반환한다. */
    @Transactional
    public StoreOnboardingResponse confirmOnboardingStep(AccountPrincipal principal, long storeId,
                                                        OnboardingStepCode stepCode) {
        Store store = lockOwnedStoreForSetup(principal, storeId);
        completeStep(store, stepCode);
        List<StoreOnboardingStep> savedSteps = onboardingSteps.findAllByStore_Id(store.getId());
        return StoreOnboardingResponse.from(store.getId(), savedSteps);
    }

    /** 점주의 소유 점포를 확인한 뒤 기본 정보와 상권 분류를 갱신한다. */
    @Transactional
    public Store update(AccountPrincipal principal, long storeId, StoreRequest request) {
        Store store = lockOwnedStoreForSetup(principal, storeId);
        store.updateBasicInfo(request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        completeStep(store, OnboardingStepCode.STORE_REGISTRATION);
        return store;
    }

    /** 첫 결제 전이거나 유효 이용권이 있는 소유 점주의 재고 알림 설정을 저장한다. */
    @Transactional
    public Store updateStockAlerts(AccountPrincipal principal, long storeId,
                                   boolean headerEnabled, boolean emailEnabled, LocalTime dailySendAt) {
        Store store = lockOwnedStoreForSetup(principal, storeId);
        store.updateStockAlerts(headerEnabled, emailEnabled, dailySendAt);
        return store;
    }

    /** 점포 설정 쓰기를 직렬화하고 기존 소유권·이용권 정책을 적용한다. */
    private Store lockOwnedStoreForSetup(AccountPrincipal principal, long storeId) {
        requireOwner(principal);

        // 역할을 확인한 후 소유 점포 행만 잠근다. 타 점포 ID는 404로 처리한다.
        Store store = storeRepository.findLockedByIdAndOwnerId(storeId, principal.accountId())
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));

        assertStoreSetupAllowed(principal.accountId());
        return store;
    }

    private static void requireOwner(AccountPrincipal principal) {
        if (principal.role() != AccountRole.OWNER) {
            throw new BusinessException(ErrorCode.ACCESS_DENIED);
        }
    }

    private void assertStoreSetupAllowed(long ownerId) {
        entitlementAccess.requireInitialSetupAccess(ownerId);
    }

    /** 점포 등록과 같은 트랜잭션에서 단계 최초 완료 시각을 기록한다. */
    private void completeStep(Store store, OnboardingStepCode code) {
        StoreOnboardingStep step = onboardingSteps.findByStore_IdAndStepCode(store.getId(), code)
                .orElseGet(() -> StoreOnboardingStep.start(store, code));
        step.completeOnce(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        onboardingSteps.save(step);
    }
}
