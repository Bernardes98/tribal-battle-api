package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMerchantDeal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameMerchantDealRepository extends JpaRepository<GameMerchantDeal, UUID> {

    long countByWorldIdAndVisitAndOffer(UUID worldId, long visit, int offer);

    List<GameMerchantDeal> findAllByPlayerIdAndVisit(UUID playerId, long visit);

    boolean existsByPlayerIdAndVisitAndOffer(UUID playerId, long visit, int offer);
}
