package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMessageParticipant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameMessageParticipantRepository extends JpaRepository<GameMessageParticipant, UUID> {

    List<GameMessageParticipant> findAllByPlayerIdAndArchivedFalse(UUID playerId);

    List<GameMessageParticipant> findAllByThreadId(UUID threadId);

    List<GameMessageParticipant> findAllByThreadIdIn(java.util.Collection<UUID> threadIds);

    Optional<GameMessageParticipant> findByThreadIdAndPlayerId(UUID threadId, UUID playerId);

    @Query("""
            select count(p) from GameMessageParticipant p, GameMessageThread t
            where p.threadId = t.id and p.playerId = :playerId and p.archived = false
              and (p.lastReadAt is null or p.lastReadAt < t.lastMessageAt)
            """)
    long countUnread(@Param("playerId") UUID playerId);
}
