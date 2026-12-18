package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillageGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameVillageGroupRepository extends JpaRepository<GameVillageGroup, UUID> {

    List<GameVillageGroup> findAllByPlayerId(UUID playerId);

    long countByPlayerId(UUID playerId);
}
