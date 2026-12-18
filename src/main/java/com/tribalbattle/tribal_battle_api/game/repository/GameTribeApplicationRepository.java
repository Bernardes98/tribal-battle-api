package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeApplication;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeApplication.Status;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameTribeApplicationRepository extends JpaRepository<GameTribeApplication, UUID> {

    List<GameTribeApplication> findAllByTribeIdAndStatusOrderByCreatedAtAsc(UUID tribeId, Status status);

    long countByTribeIdAndStatus(UUID tribeId, Status status);

    List<GameTribeApplication> findAllByPlayerIdAndStatus(UUID playerId, Status status);

    long countByPlayerIdAndStatus(UUID playerId, Status status);

    boolean existsByTribeIdAndPlayerIdAndStatus(UUID tribeId, UUID playerId, Status status);

    List<GameTribeApplication> findAllByPlayerIdOrderByCreatedAtDesc(UUID playerId, Pageable page);
}
