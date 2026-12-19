package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameAbuseReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameAbuseReportRepository extends JpaRepository<GameAbuseReport, UUID> {

    List<GameAbuseReport> findTop100ByStatusOrderByCreatedAtAsc(GameAbuseReport.Status status);

    List<GameAbuseReport> findTop100ByStatusNotOrderByResolvedAtDesc(GameAbuseReport.Status status);

    long countByStatus(GameAbuseReport.Status status);

    long countByTargetPlayerId(UUID targetPlayerId);

    boolean existsByReporterPlayerIdAndKindAndContentIdAndStatus(UUID reporterPlayerId, GameAbuseReport.Kind kind,
                                                                 String contentId, GameAbuseReport.Status status);
}
