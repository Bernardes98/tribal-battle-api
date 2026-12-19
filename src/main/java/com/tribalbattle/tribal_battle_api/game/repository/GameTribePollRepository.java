package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribePoll;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameTribePollRepository extends JpaRepository<GameTribePoll, UUID> {

    List<GameTribePoll> findAllByTribeIdOrderByCreatedAtDesc(UUID tribeId);

    void deleteAllByTribeId(UUID tribeId);
}
