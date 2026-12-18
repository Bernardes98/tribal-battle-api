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

    /** Points and villages of all players of a world, summed per day. */
    @org.springframework.data.jpa.repository.Query("""
            select d.day as day, sum(d.points) as points, sum(d.villages) as villages, count(d) as players
            from GamePlayerPointsDay d, GamePlayer p
            where p.id = d.playerId and p.worldId = :worldId and d.day >= :from
            group by d.day
            order by d.day
            """)
    List<WorldDay> worldDays(@org.springframework.data.repository.query.Param("worldId") UUID worldId,
                             @org.springframework.data.repository.query.Param("from") LocalDate from);

    interface WorldDay {
        LocalDate getDay();

        Long getPoints();

        Long getVillages();

        Long getPlayers();
    }
}
