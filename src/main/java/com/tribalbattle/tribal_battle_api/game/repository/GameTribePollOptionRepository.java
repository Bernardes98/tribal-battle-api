package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribePollOption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface GameTribePollOptionRepository extends JpaRepository<GameTribePollOption, UUID> {

    List<GameTribePollOption> findAllByPollIdInOrderByPosition(Collection<UUID> pollIds);

    void deleteAllByPollId(UUID pollId);
}
