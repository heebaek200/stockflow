package com.stockflow.stockflow.recommendation.repository;

import com.stockflow.stockflow.recommendation.entity.StoreSeason;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 점포별 시즌 목록을 조회하고 교체할 때 기존 목록을 삭제한다. */
public interface StoreSeasonRepository extends JpaRepository<StoreSeason, Long> {

    List<StoreSeason> findByStore_IdOrderByIdAsc(long storeId);

    /** 전체 교체 시 요청 점포의 시즌만 삭제한다. */
    @Modifying
    @Query("delete from StoreSeason s where s.store.id = :storeId")
    void deleteAllForStore(@Param("storeId") long storeId);
}