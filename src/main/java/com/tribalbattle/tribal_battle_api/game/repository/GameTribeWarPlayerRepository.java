package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeWarPlayer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameTribeWarPlayerRepository extends JpaRepository<GameTribeWarPlayer, GameTribeWarPlayer.Key> {

    List<GameTribeWarPlayer> findAllByWarId(UUID warId);
}
