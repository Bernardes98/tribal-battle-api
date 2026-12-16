package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface GameTribeMemberRepository extends JpaRepository<GameTribeMember, UUID> {

    List<GameTribeMember> findAllByTribeId(UUID tribeId);

    List<GameTribeMember> findAllByPlayerIdIn(Collection<UUID> playerIds);

    long countByTribeId(UUID tribeId);
}
