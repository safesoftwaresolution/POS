package com.sciencebot.pos.cashregister.internal.repositories;

import com.sciencebot.pos.cashregister.internal.entities.CashMovement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CashMovementRepository extends JpaRepository<CashMovement, Long> {

    List<CashMovement> findBySessionIdAndStoreIdOrderByIdDesc(Long sessionId, Long storeId);
}
