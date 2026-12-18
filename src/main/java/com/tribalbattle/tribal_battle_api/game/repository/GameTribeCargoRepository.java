package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeCargo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameTribeCargoRepository extends JpaRepository<GameTribeCargo, UUID> {

    List<GameTribeCargo> findAllByTribeIdOrderByCreatedAtAscNameAsc(UUID tribeId);

    long countByTribeId(UUID tribeId);

    boolean existsByTribeIdAndNameIgnoreCase(UUID tribeId, String name);
}
