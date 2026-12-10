package com.stockflow.stockflow.ordering.repository;

import com.stockflow.stockflow.ordering.entity.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * 거래처의 기본 저장 및 조회를 제공한다.
 */
public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    java.util.Optional<Supplier> findByIdAndOwner_Id(long id, long ownerId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT s FROM Supplier s WHERE s.id = :id AND s.owner.id = :ownerId")
    java.util.Optional<Supplier> findLocked(long id, long ownerId);

    java.util.Optional<Supplier> findByIdAndOwner_IdAndDeletedAtIsNull(long id, long ownerId);

    org.springframework.data.domain.Page<Supplier> findByOwner_IdAndDeletedAtIsNullOrderByIdDesc(long ownerId, org.springframework.data.domain.Pageable page);
}
