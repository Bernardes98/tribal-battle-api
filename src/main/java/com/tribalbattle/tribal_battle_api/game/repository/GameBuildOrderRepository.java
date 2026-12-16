package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.BuildOrder;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameBuildOrderRepository extends JpaRepository<BuildOrder, UUID> {

    /** Villages with constructions that finished but were not applied yet. */
    @Query("select distinct o.village.id from BuildOrder o where o.finishesAt <= :now")
    List<UUID> villagesWithFinishedOrders(@Param("now") Instant now, Pageable pageable);
}
