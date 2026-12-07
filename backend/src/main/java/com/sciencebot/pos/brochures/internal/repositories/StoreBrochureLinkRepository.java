package com.sciencebot.pos.brochures.internal.repositories;

import com.sciencebot.pos.brochures.internal.entities.StoreBrochureLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StoreBrochureLinkRepository extends JpaRepository<StoreBrochureLink, Long> {

    Optional<StoreBrochureLink> findByPublicCode(String publicCode);
}
