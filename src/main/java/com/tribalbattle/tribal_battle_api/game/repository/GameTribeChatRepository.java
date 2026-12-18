package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GameTribeChatRepository extends JpaRepository<GameTribeChatMessage, Long> {

    List<GameTribeChatMessage> findAllByTribeIdOrderByIdDesc(UUID tribeId, Pageable pageable);

    List<GameTribeChatMessage> findAllByTribeIdAndIdGreaterThanOrderByIdAsc(UUID tribeId, Long after, Pageable pageable);

    long countByTribeIdAndIdGreaterThanAndPlayerIdIsNot(UUID tribeId, Long after, UUID playerId);

    long countByTribeIdAndIdGreaterThanAndPlayerIdIsNull(UUID tribeId, Long after);

    Optional<GameTribeChatMessage> findFirstByTribeIdOrderByIdDesc(UUID tribeId);

    Optional<GameTribeChatMessage> findFirstByPlayerIdOrderByIdDesc(UUID playerId);
}
