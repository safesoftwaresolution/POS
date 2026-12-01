package com.sciencebot.pos.subscriptions.internal.repositories;

import com.sciencebot.pos.subscriptions.internal.entities.SubscriptionEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SubscriptionEventRepository extends JpaRepository<SubscriptionEvent, Long> {
    List<SubscriptionEvent> findByStoreIdOrderByIdAsc(Long storeId);
}
