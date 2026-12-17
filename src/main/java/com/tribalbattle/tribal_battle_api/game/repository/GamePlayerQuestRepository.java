package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerQuest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GamePlayerQuestRepository extends JpaRepository<GamePlayerQuest, UUID> {

    List<GamePlayerQuest> findAllByPlayerId(UUID playerId);
}
