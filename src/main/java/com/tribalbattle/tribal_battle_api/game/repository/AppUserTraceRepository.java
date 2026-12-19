package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.AppUserTrace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppUserTraceRepository extends JpaRepository<AppUserTrace, UUID> {

    List<AppUserTrace> findAllByUserIdIn(java.util.Collection<UUID> userIds);

    Optional<AppUserTrace> findByUserIdAndKindAndValueHash(UUID userId, AppUserTrace.Kind kind, String valueHash);

    /** Other users seen on the same device, ever. */
    @Query("""
            select distinct other.userId from AppUserTrace mine, AppUserTrace other
            where mine.userId = :userId and mine.kind = 'DEVICE'
              and other.kind = 'DEVICE' and other.valueHash = mine.valueHash and other.userId <> :userId
            """)
    List<UUID> sameDevice(@Param("userId") UUID userId);

    /** Other users seen on the same network since {@code since}, both of them. */
    @Query("""
            select distinct other.userId from AppUserTrace mine, AppUserTrace other
            where mine.userId = :userId and mine.kind = 'IP' and mine.lastSeen >= :since
              and other.kind = 'IP' and other.valueHash = mine.valueHash and other.userId <> :userId
              and other.lastSeen >= :since
            """)
    List<UUID> sameNetwork(@Param("userId") UUID userId, @Param("since") Instant since);

    /** Users seen on this device. */
    @Query("select distinct t.userId from AppUserTrace t where t.kind = 'DEVICE' and t.valueHash = :hash")
    List<UUID> usersOfDevice(@Param("hash") String hash);
}
