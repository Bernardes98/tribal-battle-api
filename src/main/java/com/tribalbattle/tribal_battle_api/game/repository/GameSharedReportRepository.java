package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameSharedReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface GameSharedReportRepository extends JpaRepository<GameSharedReport, UUID> {

    boolean existsByTribeIdAndSourceReportId(UUID tribeId, UUID sourceReportId);
}
