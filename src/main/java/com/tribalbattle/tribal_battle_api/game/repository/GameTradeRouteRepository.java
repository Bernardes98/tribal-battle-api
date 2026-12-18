package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTradeRoute;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameTradeRouteRepository extends JpaRepository<GameTradeRoute, UUID> {

    List<GameTradeRoute> findAllByPlayerIdOrderByCreatedAtAsc(UUID playerId);

    long countByPlayerId(UUID playerId);

    @Query("select r.id from GameTradeRoute r where r.active = true and r.nextRunAt <= :now order by r.nextRunAt")
    List<UUID> findIdsDue(@Param("now") Instant now, Pageable page);
}
