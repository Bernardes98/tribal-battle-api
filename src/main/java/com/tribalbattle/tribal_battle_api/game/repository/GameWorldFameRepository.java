package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameWorldFame;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GameWorldFameRepository extends JpaRepository<GameWorldFame, UUID> {

    List<GameWorldFame> findAllByOrderByEndedAtDesc();
}
