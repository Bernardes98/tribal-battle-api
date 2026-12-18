package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameSupportRequest;
import com.tribalbattle.tribal_battle_api.game.entity.GameSupportRequest.Status;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameSupportRequestRepository extends JpaRepository<GameSupportRequest, UUID> {

    List<GameSupportRequest> findAllByTribeIdAndStatusOrderByCreatedAtAsc(UUID tribeId, Status status);

    Optional<GameSupportRequest> findFirstByVillageIdAndStatus(UUID villageId, Status status);

    long countByPlayerIdAndStatus(UUID playerId, Status status);
}
