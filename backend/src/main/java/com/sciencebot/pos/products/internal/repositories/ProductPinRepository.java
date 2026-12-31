package com.sciencebot.pos.products.internal.repositories;

import com.sciencebot.pos.products.internal.entities.ProductPin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Set;

public interface ProductPinRepository extends JpaRepository<ProductPin, Long> {

    @Query("select p.productId from ProductPin p where p.userId = :userId")
    Set<Long> findProductIdsByUserId(@Param("userId") Long userId);

    boolean existsByUserIdAndProductId(Long userId, Long productId);

    void deleteByUserIdAndProductId(Long userId, Long productId);
}
