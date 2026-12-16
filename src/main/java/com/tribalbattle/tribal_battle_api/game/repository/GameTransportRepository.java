package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTransport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameTransportRepository extends JpaRepository<GameTransport, UUID> {

    List<GameTransport> findByArrivesAtLessThanEqualOrderByArrivesAtAsc(Instant now, Pageable pageable);

    List<GameTransport> findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(UUID originVillageId, UUID targetVillageId);

    @Query("select coalesce(sum(t.merchants), 0) from GameTransport t where t.originVillageId = :villageId")
    long merchantsOut(@Param("villageId") UUID villageId);
}
