package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.FarmResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FarmResultRepository extends JpaRepository<FarmResult, UUID> {

    Optional<FarmResult> findByPlayerIdAndTargetVillageId(UUID playerId, UUID targetVillageId);

    List<FarmResult> findAllByPlayerIdAndTargetVillageIdIn(UUID playerId, Collection<UUID> targetVillageIds);
}
