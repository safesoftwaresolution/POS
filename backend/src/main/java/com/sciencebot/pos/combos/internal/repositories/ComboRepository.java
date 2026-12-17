package com.sciencebot.pos.combos.internal.repositories;

import com.sciencebot.pos.combos.internal.entities.Combo;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ComboRepository extends JpaRepository<Combo, Long> {

    @EntityGraph(attributePaths = "items")
    List<Combo> findByStoreIdOrderByName(Long storeId);

    @EntityGraph(attributePaths = "items")
    List<Combo> findByStoreIdAndActiveTrueOrderByName(Long storeId);

    @EntityGraph(attributePaths = "items")
    Optional<Combo> findByIdAndStoreId(Long id, Long storeId);

    boolean existsByStoreIdAndItems_ProductId(Long storeId, Long productId);
}
