package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameBuildOrderRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Applies finished constructions of villages nobody opened, so stored points
 * (map, rankings) stay current.
 */
@Service
@RequiredArgsConstructor
public class VillageSettler {

    private static final int BATCH_SIZE = 100;

    private final GameBuildOrderRepository buildOrderRepository;
    private final GameVillageRepository villageRepository;
    private final GameWorldRepository worldRepository;

    @Transactional
    public int settle(Instant now) {
        List<UUID> ids = buildOrderRepository.villagesWithFinishedOrders(now, PageRequest.of(0, BATCH_SIZE));
        List<GameVillage> villages = new java.util.ArrayList<>(villageRepository.findAllById(ids));
        villages.addAll(villageRepository.findTop100ByPoints(0));
        Map<UUID, GameWorld> worlds = new HashMap<>();
        for (GameVillage village : villages) {
            GameWorld world = worlds.computeIfAbsent(village.getWorldId(), id -> worldRepository.findById(id).orElseThrow());
            VillageEngine.synchronize(village, world.getSpeed(), now);
            villageRepository.save(village);
        }
        return villages.size();
    }
}
