package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameReportRepository extends JpaRepository<GameReport, UUID> {

    List<GameReport> findAllByPlayerIdOrderByEventAtDesc(UUID playerId, Pageable pageable);

    long countByPlayerIdAndReadAtIsNull(UUID playerId);
}
