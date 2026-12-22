package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameWallPost;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GameWallPostRepository extends JpaRepository<GameWallPost, UUID> {

    List<GameWallPost> findTop50ByOwnerIdOrderByCreatedAtDesc(UUID ownerId);

    boolean existsByOwnerIdAndAuthorIdAndCreatedAtAfter(UUID ownerId, UUID authorId, Instant after);
}
