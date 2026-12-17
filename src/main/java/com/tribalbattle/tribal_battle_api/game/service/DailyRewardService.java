package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.DailyDayResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.DailyRewardResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.DailyReward;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One chest a day; a longer streak gives a better chest. */
@Service
@RequiredArgsConstructor
public class DailyRewardService {

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;

    @Transactional(readOnly = true)
    public DailyRewardResponse state(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        GamePlayer player = access.requirePlayer(user, worldId);
        return response(player, access.now());
    }

    /** Opens today's chest into this village: resources up to the warehouse limit, plus any coin. */
    @Transactional
    public DailyRewardResponse claim(String authorizationHeader, UUID villageId) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(context.world());
        GamePlayer player = context.player();
        Instant now = context.now();
        if (!DailyReward.available(player.getDailyClaimedOn(), now)) {
            throw GameException.conflict("DAILY_ALREADY_CLAIMED", "Você já abriu o baú de hoje. Volte amanhã!");
        }
        int day = DailyReward.nextDay(player.getDailyClaimedOn(), player.getDailyStreak(), now);
        DailyReward.Day chest = DailyReward.WEEK.get(day - 1);

        GameVillage village = context.village();
        long cap = VillageEngine.storageCapacity(village);
        Resources r = chest.resources();
        village.setWood(Math.max(village.getWood(), Math.min(cap, village.getWood() + r.wood())));
        village.setStone(Math.max(village.getStone(), Math.min(cap, village.getStone() + r.stone())));
        village.setIron(Math.max(village.getIron(), Math.min(cap, village.getIron() + r.iron())));
        village.setCoins(village.coinCount() + chest.coins());
        villageRepository.save(village);

        player.setDailyStreak(day);
        player.setDailyClaimedOn(DailyReward.today(now));
        playerRepository.save(player);
        return response(player, now);
    }

    private static DailyRewardResponse response(GamePlayer player, Instant now) {
        boolean available = DailyReward.available(player.getDailyClaimedOn(), now);
        int day = DailyReward.nextDay(player.getDailyClaimedOn(), player.getDailyStreak(), now);
        int claimedDays = available ? day - 1 : day;
        List<DailyDayResponse> week = DailyReward.WEEK.stream()
                .map(d -> new DailyDayResponse(d.day(),
                        new ResourceAmounts(d.resources().wood(), d.resources().stone(), d.resources().iron()),
                        d.coins()))
                .toList();
        return new DailyRewardResponse(day, available, claimedDays, DailyReward.nextReset(now), week);
    }
}
