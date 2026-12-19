package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeProposal;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameTribeProposalRepository extends JpaRepository<GameTribeProposal, UUID> {

    List<GameTribeProposal> findAllByTribeId(UUID tribeId);

    List<GameTribeProposal> findAllByOtherTribeId(UUID otherTribeId);

    Optional<GameTribeProposal> findByTribeIdAndOtherTribeId(UUID tribeId, UUID otherTribeId);

    void deleteAllByTribeId(UUID tribeId);

    void deleteAllByOtherTribeId(UUID otherTribeId);
}
