package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;

import java.util.List;
import java.util.UUID;

public interface GameReportRepository extends JpaRepository<GameReport, UUID> {

    List<GameReport> findAllByPlayerIdOrderByEventAtDescIdDesc(UUID playerId, Pageable pageable);

    long countByPlayerIdAndReadAtIsNull(UUID playerId);

    List<GameReport> findAllByPlayerIdAndKindInOrderByEventAtDescIdDesc(UUID playerId, Collection<String> kinds, Pageable pageable);

    List<GameReport> findAllByPlayerIdAndStarredTrueOrderByEventAtDescIdDesc(UUID playerId, Pageable pageable);

    List<GameReport> findAllByPlayerIdAndReadAtIsNullOrderByEventAtDescIdDesc(UUID playerId, Pageable pageable);

    List<GameReport> findAllByPlayerIdAndIdIn(UUID playerId, Collection<UUID> ids);

    /** Reports whose title contains {@code pattern} (already lower case, with % around it), newest first. */
    @Query("select r from GameReport r where r.playerId = :playerId and lower(r.title) like :pattern escape '\\' order by r.eventAt desc, r.id desc")
    List<GameReport> search(@Param("playerId") UUID playerId, @Param("pattern") String pattern, Pageable pageable);

    /** The report just older than the given one, in the list's order. */
    @Query("select r.id from GameReport r where r.playerId = :playerId and (r.eventAt < :eventAt or (r.eventAt = :eventAt and r.id < :id))"
            + " order by r.eventAt desc, r.id desc")
    List<UUID> olderThan(@Param("playerId") UUID playerId, @Param("eventAt") Instant eventAt, @Param("id") UUID id, Pageable pageable);

    /** The report just newer than the given one, in the list's order. */
    @Query("select r.id from GameReport r where r.playerId = :playerId and (r.eventAt > :eventAt or (r.eventAt = :eventAt and r.id > :id))"
            + " order by r.eventAt asc, r.id asc")
    List<UUID> newerThan(@Param("playerId") UUID playerId, @Param("eventAt") Instant eventAt, @Param("id") UUID id, Pageable pageable);

    @Modifying
    @Query("update GameReport r set r.readAt = :now where r.playerId = :playerId and r.readAt is null")
    int markAllRead(@Param("playerId") UUID playerId, @Param("now") Instant now);

    @Modifying
    @Query("delete from GameReport r where r.playerId = :playerId and r.readAt is not null and r.starred = false")
    int deleteRead(@Param("playerId") UUID playerId);
}
