package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameMessage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameMessageRepository extends JpaRepository<GameMessage, UUID> {

    List<GameMessage> findAllByThreadIdOrderByCreatedAtAsc(UUID threadId);

    long countByThreadId(UUID threadId);
}
