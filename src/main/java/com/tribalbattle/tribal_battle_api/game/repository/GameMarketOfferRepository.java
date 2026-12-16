package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMarketOffer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface GameMarketOfferRepository extends JpaRepository<GameMarketOffer, UUID> {

    List<GameMarketOffer> findAllByVillageIdOrderByCreatedAtDesc(UUID villageId);

    List<GameMarketOffer> findTop200ByWorldIdAndVillageIdNotOrderByCreatedAtDesc(UUID worldId, UUID villageId);

    long countByVillageId(UUID villageId);

    @Query("select coalesce(sum(o.merchants), 0) from GameMarketOffer o where o.villageId = :villageId")
    long merchantsReserved(@Param("villageId") UUID villageId);
}
