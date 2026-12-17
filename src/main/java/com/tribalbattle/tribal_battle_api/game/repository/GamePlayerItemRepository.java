package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GamePlayerItemRepository extends JpaRepository<GamePlayerItem, UUID> {

    List<GamePlayerItem> findAllByPlayerIdOrderByFoundAtAsc(UUID playerId);
}
