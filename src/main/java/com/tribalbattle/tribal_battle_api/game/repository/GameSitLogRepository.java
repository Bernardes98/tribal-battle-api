package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameSitLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameSitLogRepository extends JpaRepository<GameSitLog, UUID> {

    List<GameSitLog> findTop50ByOwnerPlayerIdOrderByCreatedAtDesc(UUID ownerPlayerId);
}
