package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameSupport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameSupportRepository extends JpaRepository<GameSupport, UUID> {

    List<GameSupport> findAllByHostVillageId(UUID hostVillageId);

    List<GameSupport> findAllByOriginVillageId(UUID originVillageId);

    Optional<GameSupport> findByOriginVillageIdAndHostVillageId(UUID originVillageId, UUID hostVillageId);
}
