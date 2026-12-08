package com.sciencebot.pos.stores.internal.repositories;

import com.sciencebot.pos.stores.internal.entities.StoreDocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface StoreDocumentRepository extends JpaRepository<StoreDocumentEntity, Long> {
    List<StoreDocumentEntity> findByStoreId(Long storeId);

    /** Updates only the key, so a review saved meanwhile is never overwritten. */
    @Transactional
    @Modifying
    @Query("update StoreDocumentEntity d set d.documentKey = :key where d.id = :id and d.documentKey is null")
    int linkPrivateKey(@Param("id") Long id, @Param("key") String key);
}