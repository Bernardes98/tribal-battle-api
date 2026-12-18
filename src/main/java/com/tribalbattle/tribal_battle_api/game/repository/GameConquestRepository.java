package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameConquest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameConquestRepository extends JpaRepository<GameConquest, UUID> {

    List<GameConquest> findAllByWorldIdOrderByConqueredAtDescIdDesc(UUID worldId, Pageable page);

    List<GameConquest> findAllByWorldIdAndNewTribeIdOrderByConqueredAtDescIdDesc(UUID worldId, UUID tribeId, Pageable page);

    List<GameConquest> findAllByWorldIdAndOldTribeIdOrderByConqueredAtDescIdDesc(UUID worldId, UUID tribeId, Pageable page);

    /** Conquests the player made or suffered, newest first. */
    @Query("""
            select c from GameConquest c
            where c.newOwnerId = :playerId or c.oldOwnerId = :playerId
            order by c.conqueredAt desc, c.id desc
            """)
    List<GameConquest> involving(@Param("playerId") UUID playerId, Pageable page);

    long countByWorldIdAndConqueredAtGreaterThanEqual(UUID worldId, Instant since);

    List<GameConquest> findAllByWorldIdAndConqueredAtGreaterThanEqual(UUID worldId, Instant since);
}
