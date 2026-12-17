package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerAchievement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GamePlayerAchievementRepository extends JpaRepository<GamePlayerAchievement, UUID> {

    List<GamePlayerAchievement> findAllByPlayerId(UUID playerId);
}
