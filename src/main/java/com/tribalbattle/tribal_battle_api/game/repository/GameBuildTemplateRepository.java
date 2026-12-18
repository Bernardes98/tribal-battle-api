package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameBuildTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameBuildTemplateRepository extends JpaRepository<GameBuildTemplate, UUID> {

    List<GameBuildTemplate> findAllByPlayerIdOrderByCreatedAtAsc(UUID playerId);

    long countByPlayerId(UUID playerId);
}
