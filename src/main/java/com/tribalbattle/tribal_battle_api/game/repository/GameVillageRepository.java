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

    /** Owner, place and points of every village of a world, for continent rankings. */
    @Query("""
            select v.playerId as playerId, v.x as x, v.y as y, v.points as points
            from GameVillage v
            where v.worldId = :worldId
            """)
    List<VillagePoints> villagePoints(@Param("worldId") UUID worldId);

    interface VillagePoints {
        UUID getPlayerId();

        Integer getX();

        Integer getY();

        Integer getPoints();
    }

    interface PlayerScore {
        UUID getPlayerId();

        Long getPoints();

        Long getVillages();
    }

    long countByPlayerId(UUID playerId);

    /** Units of a type that a player has marching (attacks and returns). */
    @Query(value = """
            select coalesce(sum(u.amount), 0) from game_command_unit u
            join game_command c on c.id = u.command_id
            join game_village v on v.id = c.origin_village_id
            where v.player_id = :playerId and u.unit = :unit
            """, nativeQuery = true)
    long unitsMarching(@Param("playerId") UUID playerId, @Param("unit") String unit);

    /** Units of a type that a player has stationed as support in other villages. */
    @Query(value = """
            select coalesce(sum(u.amount), 0) from game_support_unit u
            join game_support s on s.id = u.support_id
            join game_village v on v.id = s.origin_village_id
            where v.player_id = :playerId and u.unit = :unit
            """, nativeQuery = true)
    long unitsSupporting(@Param("playerId") UUID playerId, @Param("unit") String unit);

    /** Villages created before points were stored (every real village has at least the hall's points). */
    List<GameVillage> findTop100ByPoints(Integer points);

    List<GameVillage> findAllByPlayerIdOrderByCreatedAtAsc(UUID playerId);

    List<GameVillage> findAllByPlayerIdIn(java.util.Collection<UUID> playerIds);

    boolean existsByWorldIdAndXAndY(UUID worldId, Integer x, Integer y);

    List<GameVillage> findAllByWorldIdAndXBetweenAndYBetween(
            UUID worldId,
            Integer minX,
            Integer maxX,
            Integer minY,
            Integer maxY
    );

    long countByWorldIdAndPlayerIdIsNotNull(UUID worldId);

    long countByWorldId(UUID worldId);

    java.util.Optional<com.tribalbattle.tribal_battle_api.game.entity.GameVillage> findFirstByWorldIdAndPlayerIdIsNotNullOrderByPointsDescCreatedAtAsc(UUID worldId);

    /** Villages per tribe in a world, biggest first. */
    @Query("""
            select m.tribeId as tribeId, count(v) as villages
            from GameVillage v, GameTribeMember m
            where v.playerId = m.playerId and v.worldId = :worldId
            group by m.tribeId
            order by count(v) desc
            """)
    List<TribeVillages> villagesPerTribe(@org.springframework.data.repository.query.Param("worldId") UUID worldId);

    interface TribeVillages {
        UUID getTribeId();

        Long getVillages();
    }

    /** Total points of a player, used for morale. */
    @Query("select coalesce(sum(v.points), 0) from GameVillage v where v.playerId = :playerId")
    long totalPoints(@org.springframework.data.repository.query.Param("playerId") UUID playerId);

    /** Total points of a player's other villages, as stored. */
    @Query("select coalesce(sum(v.points), 0) from GameVillage v where v.playerId = :playerId and v.id <> :villageId")
    long totalPointsExcept(@org.springframework.data.repository.query.Param("playerId") UUID playerId,
                           @org.springframework.data.repository.query.Param("villageId") UUID villageId);

    /** Villages that follow a build template, oldest checked first by id order. */
    @org.springframework.data.jpa.repository.Query("select v.id from GameVillage v where v.buildTemplateId is not null and v.playerId is not null order by v.id")
    List<UUID> findIdsFollowingTemplates(org.springframework.data.domain.Pageable page);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update GameVillage v set v.buildTemplateId = null where v.buildTemplateId = :templateId")
    int detachTemplate(@org.springframework.data.repository.query.Param("templateId") UUID templateId);

    List<GameVillage> findTop20ByWorldIdAndNameContainingIgnoreCaseOrderByPointsDesc(UUID worldId, String name);

    List<GameVillage> findTop20ByWorldIdAndNameStartingWithIgnoreCaseOrderByPointsDesc(UUID worldId, String name);
}
