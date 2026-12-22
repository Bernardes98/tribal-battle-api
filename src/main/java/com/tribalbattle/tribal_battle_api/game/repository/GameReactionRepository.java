package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameReaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameReactionRepository extends JpaRepository<GameReaction, UUID> {

    List<GameReaction> findAllByTargetIn(Collection<String> targets);

    Optional<GameReaction> findByTargetAndPlayerIdAndCode(String target, UUID playerId, String code);
}
