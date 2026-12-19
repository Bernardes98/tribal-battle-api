package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Optional;

public interface GameTribeRepository extends JpaRepository<GameTribe, UUID> {

    boolean existsByWorldIdAndTagIgnoreCase(UUID worldId, String tag);

    boolean existsByWorldIdAndNameIgnoreCase(UUID worldId, String name);

    List<GameTribe> findAllByWorldId(UUID worldId);

    long countByWorldId(UUID worldId);

    /** Locks the row: donations and skill purchases change the treasury. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from GameTribe t where t.id = :id")
    Optional<GameTribe> lockById(@Param("id") UUID id);

    @Query("select t from GameTribe t where t.worldId = :worldId and (lower(t.name) like :pattern or lower(t.tag) like :pattern)")
    List<GameTribe> search(@Param("worldId") UUID worldId, @Param("pattern") String pattern, org.springframework.data.domain.Pageable page);
}
