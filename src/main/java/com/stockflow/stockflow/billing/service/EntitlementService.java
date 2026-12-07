package com.stockflow.stockflow.billing.service;

import com.stockflow.stockflow.billing.repository.EntitlementRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@RequiredArgsConstructor
@Service
public class EntitlementService {

    private final EntitlementRepository entitlements;

    public boolean hasEntitlementHistory(long ownerId) {
        return entitlements.existsByOwnerId(ownerId);
    }

    public boolean hasActiveUnrefundedEntitlement(long ownerId, LocalDateTime now) {
        return entitlements.existsActiveUnrefundedByOwnerId(ownerId, now);
    }
}
