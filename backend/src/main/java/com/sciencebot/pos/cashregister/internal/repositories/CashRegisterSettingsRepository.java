package com.sciencebot.pos.cashregister.internal.repositories;

import com.sciencebot.pos.cashregister.internal.entities.CashRegisterSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CashRegisterSettingsRepository extends JpaRepository<CashRegisterSettings, Long> {
}
