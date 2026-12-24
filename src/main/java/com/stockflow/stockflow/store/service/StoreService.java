package com.stockflow.stockflow.store.service;

import com.stockflow.stockflow._core.error.BusinessException;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow._core.pagination.PaginationRequest;
import com.stockflow.stockflow.account.entity.Owner;
import com.stockflow.stockflow.account.repository.OwnerRepository;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.billing.service.EntitlementAccessService;
import com.stockflow.stockflow.store.dto.StoreRequest;
import com.stockflow.stockflow.store.dto.StoreResponse;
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
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 점포와 첫 설정 조회·변경에 필요한 소유권과 이용권 규칙을 적용한다. */
@RequiredArgsConstructor
@Service
public class StoreService {

    private final StoreRepository storeRepository;
    private final OwnedStoreAccess ownedStores;
    private final StoreOnboardingStepRepository onboardingSteps;
    private final OwnerRepository ownerRepository;
    private final EntitlementAccessService entitlementAccess;
    private final Clock clock;

    /** 첫 이용권 획득 전이거나 활성 이용권이 있는 점주의 점포를 저장한다. */
    @Transactional
    public Store create(AccountPrincipal principal, StoreRequest request) {
        long ownerId = ownedStores.requireOwner(principal);
        entitlementAccess.requireInitialSetupAccess(ownerId);
        Owner owner = ownerRepository.findById(ownerId)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        Store store = Store.create(owner, request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        Store saved = storeRepository.save(store);
        completeStep(saved, OnboardingStepCode.STORE_REGISTRATION);
        return saved;
    }

    /** 점주의 점포만 최신순 페이지로 조회한다. */
    @Transactional(readOnly = true)
    public Page<StoreResponse> list(AccountPrincipal principal, PaginationRequest pagination) {
        long ownerId = ownedStores.requireOwner(principal);
        Page<Store> page = storeRepository.findAllByOwnerIdOrderByCreatedAtDescIdDesc(ownerId, pagination.toPageRequest());
        List<Long> ids = page.stream().filter(Store::hasDefaultStockAlerts).map(Store::getId).toList();
        Set<Long> deletable = ids.isEmpty() ? Set.of() : storeRepository.checkDeletion(ids).stream()
                .filter(check -> check.getReason() == null)
                .map(StoreRepository.DeletionCheck::getStoreId)
                .collect(Collectors.toSet());
        return page.map(store -> StoreResponse.from(store, deletable.contains(store.getId())));
    }

    /** 상세 조회에서도 같은 트랜잭션 안에서 삭제 가능 여부를 확인한다. */
    @Transactional(readOnly = true)
    public StoreResponse details(AccountPrincipal principal, long storeId) {
        return describe(get(principal, storeId));
    }

    private StoreResponse describe(Store store) {
        return StoreResponse.from(store, store.hasDefaultStockAlerts() && checkHistory(store.getId()).getReason() == null);
    }

    /** 단일 점포가 조회되지 않으면 삭제를 허용하지 않는다. */
    private StoreRepository.DeletionCheck checkHistory(long id) {
        return storeRepository.checkDeletion(List.of(id)).stream().findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
    }

    /** 점주의 소유 범위에 속한 점포 기본 정보를 조회한다. */
    @Transactional(readOnly = true)
    public Store get(AccountPrincipal principal, long storeId) {
        return ownedStores.requireStore(principal, storeId);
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
    public StoreResponse update(AccountPrincipal principal, long storeId, StoreRequest request) {
        Store store = lockOwnedStoreForSetup(principal, storeId);
        store.updateBasicInfo(request.name(), request.areaCode(), request.salesBand(), request.sizeBand());
        completeStep(store, OnboardingStepCode.STORE_REGISTRATION);
        return describe(store);
    }

    /** 이용권과 무관하게 소유권과 현재 저장 상태를 잠금 안에서 확인하고 삭제한다. */
    @Transactional
    public void delete(AccountPrincipal principal, long storeId) {
        Store store = ownedStores.lockStore(principal, storeId);
        if (!store.hasDefaultStockAlerts()) {
            throw BusinessException.conflict("재고 알림이 기본값(09:00, 헤더·이메일 켜짐)과 달라 점포를 삭제할 수 없습니다.");
        }
        String reason = checkHistory(storeId).getReason();
        if (reason != null) {
            throw BusinessException.conflict(reason + " 기록이 있어 점포를 삭제할 수 없습니다.");
        }
        onboardingSteps.findByStore_IdAndStepCode(storeId, OnboardingStepCode.STORE_REGISTRATION)
                .ifPresent(onboardingSteps::delete);
        onboardingSteps.flush();
        storeRepository.delete(store);
        storeRepository.flush();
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
        Store store = ownedStores.lockStore(principal, storeId);
        entitlementAccess.requireInitialSetupAccess(principal.accountId());
        return store;
    }

    /** 점포 등록과 같은 트랜잭션에서 단계 최초 완료 시각을 기록한다. */
    private void completeStep(Store store, OnboardingStepCode code) {
        StoreOnboardingStep step = onboardingSteps.findByStore_IdAndStepCode(store.getId(), code)
                .orElseGet(() -> StoreOnboardingStep.start(store, code));
        step.completeOnce(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
        onboardingSteps.save(step);
    }
}
