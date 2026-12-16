package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameVillageRepository extends JpaRepository<GameVillage, UUID> {

    List<GameVillage> findAllByPlayerIdOrderByCreatedAtAsc(UUID playerId);

    boolean existsByWorldIdAndXAndY(UUID worldId, Integer x, Integer y);

    List<GameVillage> findAllByWorldIdAndXBetweenAndYBetween(
            UUID worldId,
            Integer minX,
            Integer maxX,
            Integer minY,
            Integer maxY
    );
}
