package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameCommandRepository extends JpaRepository<GameCommand, UUID> {

    List<GameCommand> findByArrivesAtLessThanEqualOrderByArrivesAtAsc(Instant now, Pageable pageable);

    List<GameCommand> findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(UUID originVillageId, UUID targetVillageId);

    List<GameCommand> findByOriginVillageIdInOrTargetVillageIdIn(
            java.util.Collection<UUID> originVillageIds, java.util.Collection<UUID> targetVillageIds);

    List<GameCommand> findByTargetVillageIdInAndTypeOrderByArrivesAtAsc(
            java.util.Collection<UUID> targetVillageIds, com.tribalbattle.tribal_battle_api.game.rules.CommandType type, Pageable pageable);
}
