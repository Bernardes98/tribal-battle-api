package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeInvite;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameTribeInviteRepository extends JpaRepository<GameTribeInvite, UUID> {

    List<GameTribeInvite> findAllByPlayerId(UUID playerId);

    List<GameTribeInvite> findAllByTribeId(UUID tribeId);

    boolean existsByTribeIdAndPlayerId(UUID tribeId, UUID playerId);

    void deleteAllByPlayerId(UUID playerId);

    void deleteAllByTribeId(UUID tribeId);
}
