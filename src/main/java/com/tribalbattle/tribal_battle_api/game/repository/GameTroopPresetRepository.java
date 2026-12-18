package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTroopPreset;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameTroopPresetRepository extends JpaRepository<GameTroopPreset, UUID> {

    List<GameTroopPreset> findAllByPlayerId(UUID playerId);

    long countByPlayerId(UUID playerId);
}
