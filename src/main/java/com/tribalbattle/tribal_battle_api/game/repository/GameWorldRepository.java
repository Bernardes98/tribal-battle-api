package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameWorldRepository extends JpaRepository<GameWorld, UUID> {

    Optional<GameWorld> findBySlug(String slug);

    List<GameWorld> findAllByOrderByCreatedAtAsc();

    java.util.Optional<GameWorld> findByInviteCode(String inviteCode);

    @org.springframework.data.jpa.repository.Query("select max(w.seasonNumber) from GameWorld w")
    Integer maxSeasonNumber();
}
