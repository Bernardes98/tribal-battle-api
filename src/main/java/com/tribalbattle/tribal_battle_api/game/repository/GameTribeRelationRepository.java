package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeRelation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameTribeRelationRepository extends JpaRepository<GameTribeRelation, UUID> {

    List<GameTribeRelation> findAllByTribeId(UUID tribeId);

    Optional<GameTribeRelation> findByTribeIdAndOtherTribeId(UUID tribeId, UUID otherTribeId);

    List<GameTribeRelation> findAllByOtherTribeId(UUID otherTribeId);

    void deleteAllByTribeId(UUID tribeId);

    void deleteAllByOtherTribeId(UUID otherTribeId);
}
