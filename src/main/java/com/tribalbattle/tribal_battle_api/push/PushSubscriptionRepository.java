package com.tribalbattle.tribal_battle_api.push;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PushSubscriptionRepository extends JpaRepository<PushSubscription, UUID> {

    List<PushSubscription> findAllByUserId(UUID userId);

    Optional<PushSubscription> findByEndpoint(String endpoint);

    long deleteByUserIdAndEndpoint(UUID userId, String endpoint);
}
