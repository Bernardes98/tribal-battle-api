package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribePollVote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface GameTribePollVoteRepository extends JpaRepository<GameTribePollVote, GameTribePollVote.Key> {

    List<GameTribePollVote> findAllByPollIdIn(Collection<UUID> pollIds);

    List<GameTribePollVote> findAllByPollIdAndPlayerId(UUID pollId, UUID playerId);

    void deleteAllByPollId(UUID pollId);
}
