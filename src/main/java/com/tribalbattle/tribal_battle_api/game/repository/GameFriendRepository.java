package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameFriend;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameFriendRepository extends JpaRepository<GameFriend, UUID> {

    @Query("select f from GameFriend f where f.playerId = :me or f.friendId = :me")
    List<GameFriend> findAllOf(@Param("me") UUID me);

    @Query("select f from GameFriend f where (f.playerId = :a and f.friendId = :b) or (f.playerId = :b and f.friendId = :a)")
    Optional<GameFriend> findPair(@Param("a") UUID a, @Param("b") UUID b);
}
