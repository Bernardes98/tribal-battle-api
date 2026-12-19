package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeWar;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface GameTribeWarRepository extends JpaRepository<GameTribeWar, UUID> {

    List<GameTribeWar> findAllByWorldIdOrderByStartedAtDesc(UUID worldId);

    @Query("select w from GameTribeWar w where w.endedAt is null and "
            + "((w.tribeA = :x and w.tribeB = :y) or (w.tribeA = :y and w.tribeB = :x))")
    List<GameTribeWar> findActiveBetween(@Param("x") UUID x, @Param("y") UUID y);

    @Query("select w from GameTribeWar w where w.endedAt is null and (w.tribeA = :tribe or w.tribeB = :tribe)")
    List<GameTribeWar> findActiveOf(@Param("tribe") UUID tribe);

    @Query("select w from GameTribeWar w where w.tribeA = :tribe or w.tribeB = :tribe order by w.startedAt desc")
    List<GameTribeWar> findAllOf(@Param("tribe") UUID tribe);
}
