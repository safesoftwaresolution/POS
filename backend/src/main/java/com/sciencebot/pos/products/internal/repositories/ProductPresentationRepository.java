package com.sciencebot.pos.products.internal.repositories;

import com.sciencebot.pos.products.internal.entities.ProductPresentation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProductPresentationRepository extends JpaRepository<ProductPresentation, Long> {

    List<ProductPresentation> findByStoreIdAndProductIdOrderByUnitsPerPresentation(Long storeId, Long productId);

    Optional<ProductPresentation> findByIdAndStoreIdAndProductId(Long id, Long storeId, Long productId);

    List<ProductPresentation> findByStoreIdAndActiveTrue(Long storeId);

    long countByStoreIdAndProductIdAndActiveTrue(Long storeId, Long productId);

    boolean existsByStoreIdAndBarcode(Long storeId, String barcode);
}
