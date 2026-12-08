package com.sciencebot.pos.brochures.internal.repositories;

import com.sciencebot.pos.brochures.internal.entities.StoreBrochureFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface StoreBrochureFileRepository extends JpaRepository<StoreBrochureFile, Long> {

    List<StoreBrochureFile> findByStoreIdOrderByPositionAscIdAsc(Long storeId);

    Optional<StoreBrochureFile> findByIdAndStoreId(Long id, Long storeId);

    long countByStoreId(Long storeId);

    @Query("select coalesce(max(f.position), 0) from StoreBrochureFile f where f.storeId = :storeId")
    int maxPosition(Long storeId);

    @Query("select f.fileKey from StoreBrochureFile f")
    List<String> findAllFileKeys();
}
