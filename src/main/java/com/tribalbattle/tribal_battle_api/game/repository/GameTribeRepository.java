package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameTribeRepository extends JpaRepository<GameTribe, UUID> {

    boolean existsByWorldIdAndTagIgnoreCase(UUID worldId, String tag);

    boolean existsByWorldIdAndNameIgnoreCase(UUID worldId, String name);

    List<GameTribe> findAllByWorldId(UUID worldId);
}
