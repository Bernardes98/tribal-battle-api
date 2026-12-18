package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerBlock;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GamePlayerBlockRepository extends JpaRepository<GamePlayerBlock, UUID> {

    List<GamePlayerBlock> findAllByPlayerIdOrderByCreatedAtDesc(UUID playerId);

    Optional<GamePlayerBlock> findByPlayerIdAndBlockedId(UUID playerId, UUID blockedId);

    boolean existsByPlayerIdAndBlockedId(UUID playerId, UUID blockedId);

    long countByPlayerId(UUID playerId);

    /** Who, among these players, blocked the given one. */
    List<GamePlayerBlock> findAllByPlayerIdInAndBlockedId(Collection<UUID> playerIds, UUID blockedId);
}
