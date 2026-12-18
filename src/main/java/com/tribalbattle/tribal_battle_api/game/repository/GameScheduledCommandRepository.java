package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameScheduledCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GameScheduledCommand.Status;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameScheduledCommandRepository extends JpaRepository<GameScheduledCommand, UUID> {

    List<GameScheduledCommand> findAllByPlayerIdAndStatusOrderBySendAtAsc(UUID playerId, Status status);

    List<GameScheduledCommand> findAllByPlayerIdAndStatusNotOrderBySendAtDesc(UUID playerId, Status status, Pageable page);

    long countByPlayerIdAndStatus(UUID playerId, Status status);

    @Query("select s.id from GameScheduledCommand s where s.status = com.tribalbattle.tribal_battle_api.game.entity.GameScheduledCommand.Status.PENDING"
            + " and s.sendAt <= :now order by s.sendAt")
    List<UUID> findIdsDue(@Param("now") Instant now, Pageable page);
}
