package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.ModerationWord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModerationWordRepository extends JpaRepository<ModerationWord, String> {
}
