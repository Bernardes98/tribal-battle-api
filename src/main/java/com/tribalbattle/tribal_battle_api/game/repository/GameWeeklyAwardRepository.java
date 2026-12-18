package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameWeeklyAward;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameWeeklyAwardRepository extends JpaRepository<GameWeeklyAward, UUID> {

    boolean existsByWorldIdAndWeekStart(UUID worldId, LocalDate weekStart);

    List<GameWeeklyAward> findAllByWorldIdAndWeekStartOrderByCategoryAscPlaceAsc(UUID worldId, LocalDate weekStart);

    List<GameWeeklyAward> findAllByPlayerIdOrderByWeekStartDescCategoryAscPlaceAsc(UUID playerId);

    @Query("select max(a.weekStart) from GameWeeklyAward a where a.worldId = :worldId")
    Optional<LocalDate> lastWeek(@Param("worldId") UUID worldId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from GameWeeklyAward a where a.id = :id")
    Optional<GameWeeklyAward> lockOne(@Param("id") UUID id);
}
