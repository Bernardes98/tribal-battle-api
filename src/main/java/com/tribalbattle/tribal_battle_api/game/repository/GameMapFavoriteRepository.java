package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMapFavorite;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameMapFavoriteRepository extends JpaRepository<GameMapFavorite, UUID> {

    List<GameMapFavorite> findAllByPlayerIdOrderByCreatedAtAsc(UUID playerId);

    Optional<GameMapFavorite> findByPlayerIdAndVillageId(UUID playerId, UUID villageId);

    long countByPlayerId(UUID playerId);
}
