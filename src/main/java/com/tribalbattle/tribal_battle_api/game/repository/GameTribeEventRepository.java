package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeEvent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface GameTribeEventRepository extends JpaRepository<GameTribeEvent, UUID> {

    List<GameTribeEvent> findAllByTribeIdOrderByCreatedAtDescIdDesc(UUID tribeId, Pageable page);

    List<GameTribeEvent> findAllByTribeIdAndKindInOrderByCreatedAtDescIdDesc(UUID tribeId, Collection<String> kinds, Pageable page);
}
