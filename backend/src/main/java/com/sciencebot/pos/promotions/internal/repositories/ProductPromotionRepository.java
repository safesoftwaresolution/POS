package com.sciencebot.pos.promotions.internal.repositories;

import com.sciencebot.pos.promotions.internal.entities.ProductPromotion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProductPromotionRepository extends JpaRepository<ProductPromotion, Long> {

    List<ProductPromotion> findByStoreIdOrderByStartsOnDescNameAsc(Long storeId);

    Optional<ProductPromotion> findByIdAndStoreId(Long id, Long storeId);

    boolean existsByStoreIdAndNameIgnoreCase(Long storeId, String name);

    boolean existsByStoreIdAndNameIgnoreCaseAndIdNot(Long storeId, String name, Long id);
}
