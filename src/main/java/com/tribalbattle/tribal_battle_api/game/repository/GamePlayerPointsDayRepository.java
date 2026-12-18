package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerPointsDay;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface GamePlayerPointsDayRepository extends JpaRepository<GamePlayerPointsDay, UUID> {

    List<GamePlayerPointsDay> findAllByPlayerIdInAndDay(Collection<UUID> playerIds, LocalDate day);

    List<GamePlayerPointsDay> findAllByPlayerIdAndDayGreaterThanEqualOrderByDayAsc(UUID playerId, LocalDate from);
}
