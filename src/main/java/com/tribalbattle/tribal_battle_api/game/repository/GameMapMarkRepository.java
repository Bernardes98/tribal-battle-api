package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMapMark;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameMapMarkRepository extends JpaRepository<GameMapMark, UUID> {

    List<GameMapMark> findAllByPlayerId(UUID playerId);

    List<GameMapMark> findAllByPlayerIdInAndSharedTrue(Collection<UUID> playerIds);

    Optional<GameMapMark> findByPlayerIdAndTargetTypeAndTargetId(UUID playerId, GameMapMark.Target targetType, UUID targetId);

    long countByPlayerId(UUID playerId);
}
