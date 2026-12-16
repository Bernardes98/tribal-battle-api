package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMessageThread;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface GameMessageThreadRepository extends JpaRepository<GameMessageThread, UUID> {
}
