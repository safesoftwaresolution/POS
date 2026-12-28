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

    boolean existsByStoreIdAndProductId(Long storeId, Long productId);

    @org.springframework.data.jpa.repository.Query(
            "select p.barcode from ProductPresentation p where p.storeId = :storeId and p.barcode like concat(:prefix, '%')")
    List<String> findBarcodesWithPrefix(@org.springframework.data.repository.query.Param("storeId") Long storeId,
                                        @org.springframework.data.repository.query.Param("prefix") String prefix);
}
