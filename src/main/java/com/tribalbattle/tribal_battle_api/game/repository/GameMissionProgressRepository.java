package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMissionProgress;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameMissionProgressRepository extends JpaRepository<GameMissionProgress, UUID> {

    List<GameMissionProgress> findAllByPlayerIdAndPeriodStartIn(UUID playerId, Collection<LocalDate> starts);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from GameMissionProgress m where m.playerId = :playerId and m.period = :period"
            + " and m.periodStart = :start and m.metric = :metric")
    Optional<GameMissionProgress> lockOne(@Param("playerId") UUID playerId, @Param("period") String period,
                                          @Param("start") LocalDate start, @Param("metric") String metric);

    /** Atomic increment; 0 when the row does not exist yet. */
    @Modifying(flushAutomatically = true)
    @Query("update GameMissionProgress m set m.progress = m.progress + :amount where m.playerId = :playerId"
            + " and m.period = :period and m.periodStart = :start and m.metric = :metric")
    int increment(@Param("playerId") UUID playerId, @Param("period") String period, @Param("start") LocalDate start,
                  @Param("metric") String metric, @Param("amount") long amount);
}
