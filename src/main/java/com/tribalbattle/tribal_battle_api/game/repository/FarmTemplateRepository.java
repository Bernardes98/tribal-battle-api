package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.FarmTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FarmTemplateRepository extends JpaRepository<FarmTemplate, UUID> {

    List<FarmTemplate> findAllByPlayerId(UUID playerId);

    Optional<FarmTemplate> findByPlayerIdAndSlot(UUID playerId, String slot);
}
