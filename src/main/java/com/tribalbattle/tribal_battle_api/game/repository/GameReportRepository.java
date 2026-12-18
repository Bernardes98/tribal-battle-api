package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;

import java.util.List;
import java.util.UUID;

public interface GameReportRepository extends JpaRepository<GameReport, UUID> {

    List<GameReport> findAllByPlayerIdOrderByEventAtDesc(UUID playerId, Pageable pageable);

    long countByPlayerIdAndReadAtIsNull(UUID playerId);

    List<GameReport> findAllByPlayerIdAndKindInOrderByEventAtDesc(UUID playerId, Collection<String> kinds, Pageable pageable);

    List<GameReport> findAllByPlayerIdAndStarredTrueOrderByEventAtDesc(UUID playerId, Pageable pageable);

    List<GameReport> findAllByPlayerIdAndReadAtIsNullOrderByEventAtDesc(UUID playerId, Pageable pageable);

    List<GameReport> findAllByPlayerIdAndIdIn(UUID playerId, Collection<UUID> ids);

    @Modifying
    @Query("update GameReport r set r.readAt = :now where r.playerId = :playerId and r.readAt is null")
    int markAllRead(@Param("playerId") UUID playerId, @Param("now") Instant now);

    @Modifying
    @Query("delete from GameReport r where r.playerId = :playerId and r.readAt is not null and r.starred = false")
    int deleteRead(@Param("playerId") UUID playerId);
}
