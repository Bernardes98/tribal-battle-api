package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameForumPost;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface GameForumPostRepository extends JpaRepository<GameForumPost, UUID> {

    List<GameForumPost> findAllByTopicIdOrderByCreatedAtAsc(UUID topicId);

    long countByTopicId(UUID topicId);

    @Modifying
    @Query("delete from GameForumPost p where p.topicId = :topicId")
    void deleteAllByTopicId(@Param("topicId") UUID topicId);
}
