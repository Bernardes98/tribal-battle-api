package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerFeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GamePlayerFeatRepository extends JpaRepository<GamePlayerFeat, UUID> {

    Optional<GamePlayerFeat> findByPlayerIdAndWeekStart(UUID playerId, LocalDate weekStart);

    List<GamePlayerFeat> findAllByWorldIdAndWeekStart(UUID worldId, LocalDate weekStart);

    interface FeatTotals {
        UUID getPlayerId();

        Long getAttack();

        Long getDefense();

        Long getLoot();

        Long getConquests();
    }

    @Query("""
            select f.playerId as playerId, sum(f.attack) as attack, sum(f.defense) as defense,
                   sum(f.loot) as loot, sum(f.conquests) as conquests
            from GamePlayerFeat f
            where f.worldId = :worldId and f.weekStart >= :from
            group by f.playerId
            """)
    List<FeatTotals> totalsSince(@Param("worldId") UUID worldId, @Param("from") LocalDate from);

    @Query("""
            select f.playerId as playerId, sum(f.attack) as attack, sum(f.defense) as defense,
                   sum(f.loot) as loot, sum(f.conquests) as conquests
            from GamePlayerFeat f
            where f.playerId = :playerId
            group by f.playerId
            """)
    Optional<FeatTotals> totalsOf(@Param("playerId") UUID playerId);
}
