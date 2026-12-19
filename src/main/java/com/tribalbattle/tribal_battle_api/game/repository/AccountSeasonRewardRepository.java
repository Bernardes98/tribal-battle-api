package com.tribalbattle.tribal_battle_api.game.repository;

import com.tribalbattle.tribal_battle_api.game.entity.AccountSeasonReward;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AccountSeasonRewardRepository extends JpaRepository<AccountSeasonReward, UUID> {

    List<AccountSeasonReward> findAllByUserIdOrderByEarnedAtDescKindAsc(UUID userId);

    boolean existsByWorldId(UUID worldId);
}
