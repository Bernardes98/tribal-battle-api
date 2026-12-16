package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface GameVillageRepository extends JpaRepository<GameVillage, UUID> {

    /** Total points and village count per player, best first. */
    @Query("""
            select v.playerId as playerId, sum(v.points) as points, count(v) as villages
            from GameVillage v
            where v.worldId = :worldId and v.playerId is not null
            group by v.playerId
            order by sum(v.points) desc
            """)
    List<PlayerScore> playerScores(@Param("worldId") UUID worldId);

    interface PlayerScore {
        UUID getPlayerId();

        Long getPoints();

        Long getVillages();
    }

    long countByPlayerId(UUID playerId);

    /** Villages created before points were stored (every real village has at least the hall's points). */
    List<GameVillage> findTop100ByPoints(Integer points);

    List<GameVillage> findAllByPlayerIdOrderByCreatedAtAsc(UUID playerId);

    boolean existsByWorldIdAndXAndY(UUID worldId, Integer x, Integer y);

    List<GameVillage> findAllByWorldIdAndXBetweenAndYBetween(
            UUID worldId,
            Integer minX,
            Integer maxX,
            Integer minY,
            Integer maxY
    );
}
