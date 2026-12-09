package com.sciencebot.pos.cashregister.internal.repositories;

import com.sciencebot.pos.cashregister.internal.entities.CashSessionTotal;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CashSessionTotalRepository extends JpaRepository<CashSessionTotal, CashSessionTotal.Key> {
}
