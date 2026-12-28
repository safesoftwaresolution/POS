package com.sciencebot.pos.promotions.internal.repositories;

import com.sciencebot.pos.promotions.internal.entities.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    List<Promotion> findByStoreIdOrderByName(Long storeId);

    Optional<Promotion> findByIdAndStoreId(Long id, Long storeId);

    boolean existsByStoreIdAndNameIgnoreCase(Long storeId, String name);

    boolean existsByStoreIdAndNameIgnoreCaseAndIdNot(Long storeId, String name, Long id);
}
