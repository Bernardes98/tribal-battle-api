package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GamePlayerRepository extends JpaRepository<GamePlayer, UUID> {

    Optional<GamePlayer> findByWorldIdAndUserId(UUID worldId, UUID userId);

    List<GamePlayer> findAllByUserId(UUID userId);

    List<GamePlayer> findTop50ByNameContainingIgnoreCase(String name);

    List<GamePlayer> findAllByUserIdIn(java.util.Collection<UUID> userIds);

    boolean existsByWorldIdAndUserIdIn(UUID worldId, java.util.Collection<UUID> userIds);

    long countByWorldId(UUID worldId);

    java.util.List<com.tribalbattle.tribal_battle_api.game.entity.GamePlayer> findAllByWorldId(UUID worldId);

    boolean existsByWorldIdAndNameIgnoreCase(UUID worldId, String name);

    Optional<GamePlayer> findByWorldIdAndNameIgnoreCase(UUID worldId, String name);

    List<GamePlayer> findTop20ByWorldIdAndNameContainingIgnoreCase(UUID worldId, String name);

    List<GamePlayer> findTop20ByWorldIdAndNameStartingWithIgnoreCase(UUID worldId, String name);
}
