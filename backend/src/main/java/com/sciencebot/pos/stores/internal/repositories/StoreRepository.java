package com.sciencebot.pos.stores.internal.repositories;

import com.sciencebot.pos.stores.internal.entities.StoreEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StoreRepository extends JpaRepository<StoreEntity, Long> {

    Page<StoreEntity> findByStatus(String status, Pageable pageable);

    @Query("SELECT s FROM StoreEntity s WHERE (:status IS NULL OR s.status = :status) AND (:q IS NULL OR LOWER(s.name) LIKE LOWER(CONCAT(\'%\',CAST(:q AS string),\'%\')) OR LOWER(s.email) LIKE LOWER(CONCAT(\'%\',CAST(:q AS string),\'%\')) OR LOWER(s.phone) LIKE LOWER(CONCAT(\'%\',CAST(:q AS string),\'%\')) OR LOWER(s.taxId) LIKE LOWER(CONCAT(\'%\',CAST(:q AS string),\'%\')))")
    Page<StoreEntity> searchStores(@Param("status") String status, @Param("q") String q, Pageable pageable);

    java.util.List<StoreEntity> findByBusinessIdOrderByIdAsc(Long businessId);

    long countByStatus(String status);
    long countByEmailVerifiedTrue();
    boolean existsByEmail(String email);

    /** Whether a store that does not belong to the business already uses the email. */
    @Query("SELECT COUNT(s) > 0 FROM StoreEntity s WHERE s.email = :email "
            + "AND (s.businessId IS NULL OR s.businessId <> :businessId)")
    boolean existsByEmailOutsideBusiness(@Param("email") String email, @Param("businessId") Long businessId);

    /** Solo el estado, sin cargar la entidad: se consulta en cada petición autenticada. */
    @Query("SELECT s.status FROM StoreEntity s WHERE s.id = :id")
    java.util.Optional<String> findStatusById(@Param("id") Long id);
}