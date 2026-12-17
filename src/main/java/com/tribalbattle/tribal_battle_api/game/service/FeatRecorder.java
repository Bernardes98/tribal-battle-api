package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerFeat;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;

/**
 * Adds battle feats to the week they happened in. Runs inside the command processor's
 * transaction, which is serialized, so read-modify-write is safe.
 */
@Component
@RequiredArgsConstructor
public class FeatRecorder {

    private final GamePlayerFeatRepository featRepository;

    public static LocalDate weekOf(Instant at) {
        return LocalDate.ofInstant(at, ZoneOffset.UTC).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    public void record(UUID worldId, UUID playerId, Instant at, long attack, long defense, long loot, int conquests) {
        if (playerId == null || (attack <= 0 && defense <= 0 && loot <= 0 && conquests <= 0)) {
            return;
        }
        LocalDate week = weekOf(at);
        GamePlayerFeat feat = featRepository.findByPlayerIdAndWeekStart(playerId, week)
                .orElseGet(() -> GamePlayerFeat.builder().worldId(worldId).playerId(playerId).weekStart(week).build());
        feat.setAttack(feat.getAttack() + Math.max(0, attack));
        feat.setDefense(feat.getDefense() + Math.max(0, defense));
        feat.setLoot(feat.getLoot() + Math.max(0, loot));
        feat.setConquests(feat.getConquests() + Math.max(0, conquests));
        featRepository.save(feat);
    }
}
