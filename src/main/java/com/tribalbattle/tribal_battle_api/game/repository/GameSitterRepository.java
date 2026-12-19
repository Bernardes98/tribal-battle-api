package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameSitter;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameSitterRepository extends JpaRepository<GameSitter, UUID> {

    Optional<GameSitter> findFirstByOwnerPlayerIdAndEndedAtIsNull(UUID ownerPlayerId);

    Optional<GameSitter> findFirstByOwnerPlayerIdAndSitterPlayerIdAndEndedAtIsNull(UUID ownerPlayerId, UUID sitterPlayerId);

    List<GameSitter> findAllBySitterPlayerIdAndEndedAtIsNullOrderByCreatedAtAsc(UUID sitterPlayerId);

    long countBySitterPlayerIdAndEndedAtIsNull(UUID sitterPlayerId);
}
