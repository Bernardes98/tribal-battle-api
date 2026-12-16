package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameForumTopic;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameForumTopicRepository extends JpaRepository<GameForumTopic, UUID> {

    List<GameForumTopic> findAllByTribeIdOrderByLastPostAtDesc(UUID tribeId);
}
