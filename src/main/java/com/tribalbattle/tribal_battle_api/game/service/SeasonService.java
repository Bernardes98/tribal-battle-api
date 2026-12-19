package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.AccountSeasonsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.FinalPlayer;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.FinalStandings;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.Frame;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.Frames;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.FramesRequest;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.OpenSeason;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.RewardResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.SeasonPlayer;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.SeasonPrize;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.SeasonResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.SeasonTribe;
import com.tribalbattle.tribal_battle_api.game.entity.AccountCosmetic;
import com.tribalbattle.tribal_battle_api.game.entity.AccountSeasonReward;
import com.tribalbattle.tribal_battle_api.game.entity.AccountSeasonReward.Kind;
import com.tribalbattle.tribal_battle_api.game.entity.AccountSeasonReward.Tier;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.AccountCosmeticRepository;
import com.tribalbattle.tribal_battle_api.game.repository.AccountSeasonRewardRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Seasons: short worlds with a fixed end. When one ends, every player gets a frame for the
 * profile by their place, and the members of the three best tribes a frame for the crest.
 * The frames belong to the account and can be shown in any world, for good.
 */
@Service
@RequiredArgsConstructor
public class SeasonService {

    static final int TOP_PLAYERS = 10;
    static final int TOP_TRIBES = 3;
    public static final int MIN_DAYS = 3;
    public static final int MAX_DAYS = 90;

    private final GameAccess access;
    private final GameWorldRepository worldRepository;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final AccountSeasonRewardRepository rewardRepository;
    private final AccountCosmeticRepository cosmeticRepository;
    private final ObjectMapper objectMapper;

    /** The frame a player's place gives: everyone who finished with a village gets one. */
    static Tier playerTier(int place) {
        if (place == 1) {
            return Tier.GOLD;
        }
        if (place <= 3) {
            return Tier.SILVER;
        }
        return place <= TOP_PLAYERS ? Tier.BRONZE : Tier.WOOD;
    }

    /** The crest frame a tribe's place gives its members, or null. */
    static Tier tribeTier(int place) {
        return switch (place) {
            case 1 -> Tier.GOLD;
            case 2 -> Tier.SILVER;
            case 3 -> Tier.BRONZE;
            default -> null;
        };
    }

    static final List<SeasonPrize> PRIZES = List.of(
            new SeasonPrize("PROFILE", "GOLD", "1º lugar entre os jogadores"),
            new SeasonPrize("PROFILE", "SILVER", "2º e 3º lugares"),
            new SeasonPrize("PROFILE", "BRONZE", "4º ao 10º lugar"),
            new SeasonPrize("PROFILE", "WOOD", "Terminar a temporada com pelo menos uma aldeia"),
            new SeasonPrize("CREST", "GOLD", "Membros da tribo campeã"),
            new SeasonPrize("CREST", "SILVER", "Membros da 2ª tribo"),
            new SeasonPrize("CREST", "BRONZE", "Membros da 3ª tribo"));

    // ---------------------------------------------------------------- classification

    private record Ranked(UUID playerId, GamePlayer player, long points, UUID tribeId) {
    }

    private record TribeRank(GameTribe tribe, long points, List<UUID> members) {
    }

    private record Classification(List<Ranked> players, List<TribeRank> tribes) {
    }

    /** Players by points; tribes by points, with the domination winner first when there is one. */
    private Classification classify(GameWorld world) {
        UUID worldId = world.getId();
        Map<UUID, GamePlayer> players = playerRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        Map<UUID, UUID> tribeOf = memberRepository.findAllByPlayerIdIn(players.keySet()).stream()
                .filter(m -> tribes.containsKey(m.getTribeId()))
                .collect(Collectors.toMap(GameTribeMember::getPlayerId, GameTribeMember::getTribeId, (a, b) -> a));
        List<Ranked> ranked = new ArrayList<>();
        Map<UUID, long[]> tribePoints = new HashMap<>();
        Map<UUID, List<UUID>> tribeMembers = new HashMap<>();
        for (GameVillageRepository.PlayerScore score : villageRepository.playerScores(worldId)) {
            GamePlayer player = players.get(score.getPlayerId());
            if (player == null) {
                continue;
            }
            UUID tribeId = tribeOf.get(player.getId());
            long points = score.getPoints() == null ? 0 : score.getPoints();
            ranked.add(new Ranked(player.getId(), player, points, tribeId));
            if (tribeId != null) {
                tribePoints.computeIfAbsent(tribeId, k -> new long[1])[0] += points;
                tribeMembers.computeIfAbsent(tribeId, k -> new ArrayList<>()).add(player.getId());
            }
        }
        ranked.sort(Comparator.comparingLong(Ranked::points).reversed().thenComparing(r -> r.player().getName()));
        UUID winner = world.getWinnerTribeId();
        List<TribeRank> tribeRanks = tribePoints.entrySet().stream()
                .map(e -> new TribeRank(tribes.get(e.getKey()), e.getValue()[0], tribeMembers.get(e.getKey())))
                .sorted(Comparator.comparing((TribeRank t) -> !t.tribe().getId().equals(winner))
                        .thenComparing(Comparator.comparingLong(TribeRank::points).reversed())
                        .thenComparing(t -> t.tribe().getTag()))
                .toList();
        return new Classification(ranked, tribeRanks);
    }

    /** The classification as rows: frozen once the season has ended, live before. */
    private FinalStandings standings(GameWorld world) {
        if (world.isEnded() && world.getSeasonResult() != null) {
            return objectMapper.readValue(world.getSeasonResult(), FinalStandings.class);
        }
        Classification result = classify(world);
        List<FinalPlayer> players = new ArrayList<>();
        for (int i = 0; i < result.players().size(); i++) {
            Ranked r = result.players().get(i);
            players.add(new FinalPlayer(toPlayer(i + 1, r, result), r.player().getUserId(), r.tribeId()));
        }
        List<SeasonTribe> tribes = new ArrayList<>();
        for (int i = 0; i < result.tribes().size(); i++) {
            TribeRank t = result.tribes().get(i);
            Tier tier = tribeTier(i + 1);
            tribes.add(new SeasonTribe(i + 1, t.tribe().getId(), t.tribe().getTag(), t.tribe().getName(), t.points(),
                    t.members().size(), tier == null ? null : tier.name()));
        }
        return new FinalStandings(players, tribes);
    }

    /** The tribe a season world crowns when time runs out: the one with the most points. */
    GameTribe leadingTribe(GameWorld world) {
        List<TribeRank> tribes = classify(world).tribes();
        return tribes.isEmpty() ? null : tribes.get(0).tribe();
    }

    /** Closes a season world whose time is up; true when it did. Called with the world's domination check. */
    boolean closeIfDue(GameWorld world, Instant now) {
        if (!world.isSeason() || world.isEnded() || world.getSeasonEndsAt() == null || now.isBefore(world.getSeasonEndsAt())) {
            return false;
        }
        world.setEndedAt(world.getSeasonEndsAt());
        world.setDominationTribeId(null);
        world.setDominationSince(null);
        GameTribe leader = leadingTribe(world);
        if (leader != null) {
            world.setWinnerTribeId(leader.getId());
            world.setWinnerTribeName(leader.getName());
            world.setWinnerTribeTag(leader.getTag());
        }
        worldRepository.save(world);
        return true;
    }

    // ---------------------------------------------------------------- rewards

    /** Gives the frames of an ended season world, once. */
    @Transactional
    public void grant(GameWorld world) {
        if (!world.isSeason() || !world.isEnded() || rewardRepository.existsByWorldId(world.getId())) {
            return;
        }
        Classification result = classify(world);
        if (world.getSeasonResult() == null) {
            world.setSeasonResult(objectMapper.writeValueAsString(standings(world)));
            worldRepository.save(world);
        }
        Instant now = access.now();
        Map<UUID, String> tagOf = new HashMap<>();
        result.tribes().forEach(t -> tagOf.put(t.tribe().getId(), t.tribe().getTag()));
        Set<UUID> rewarded = new java.util.HashSet<>();
        for (int i = 0; i < result.players().size(); i++) {
            Ranked r = result.players().get(i);
            if (!rewarded.add(r.player().getUserId())) {
                continue; // one account, one frame per season (multi-accounts are not allowed anyway)
            }
            rewardRepository.save(reward(world, r.player(), Kind.PROFILE, playerTier(i + 1), i + 1,
                    r.tribeId() == null ? null : tagOf.get(r.tribeId()), now));
        }
        Map<UUID, GamePlayer> byId = result.players().stream().collect(Collectors.toMap(Ranked::playerId, Ranked::player));
        Set<UUID> crested = new java.util.HashSet<>();
        for (int i = 0; i < Math.min(TOP_TRIBES, result.tribes().size()); i++) {
            TribeRank tribe = result.tribes().get(i);
            for (UUID memberId : tribe.members()) {
                GamePlayer member = byId.get(memberId);
                if (member != null && crested.add(member.getUserId())) {
                    rewardRepository.save(reward(world, member, Kind.CREST, tribeTier(i + 1), i + 1, tribe.tribe().getTag(), now));
                }
            }
        }
    }

    private static AccountSeasonReward reward(GameWorld world, GamePlayer player, Kind kind, Tier tier, int place,
                                              String tag, Instant now) {
        return AccountSeasonReward.builder()
                .userId(player.getUserId()).worldId(world.getId()).seasonNumber(world.getSeasonNumber())
                .worldName(world.getName()).kind(kind).tier(tier).place(place)
                .playerName(player.getName()).tribeTag(tag).earnedAt(now)
                .build();
    }

    // ---------------------------------------------------------------- views

    @Transactional
    public SeasonResponse season(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GameWorld world = access.requireWorld(worldId);
        if (!world.isSeason()) {
            throw GameException.notFound("SEASON_NOT_FOUND", "Este mundo não é uma temporada.");
        }
        Instant now = access.now();
        if (closeIfDue(world, now)) {
            grant(world);
        }
        FinalStandings result = standings(world);
        List<SeasonPlayer> players = new ArrayList<>();
        SeasonPlayer me = null;
        UUID myTribeId = null;
        for (FinalPlayer p : result.players()) {
            if (players.size() < TOP_PLAYERS) {
                players.add(p.row());
            }
            if (me == null && user.getId().equals(p.userId())) {
                me = p.row();
                myTribeId = p.tribeId();
            }
        }
        List<SeasonTribe> tribes = new ArrayList<>();
        SeasonTribe myTribe = null;
        for (SeasonTribe t : result.tribes()) {
            if (tribes.size() < Math.max(TOP_TRIBES, 5)) {
                tribes.add(t);
            }
            if (t.tribeId().equals(myTribeId)) {
                myTribe = t;
            }
        }
        return new SeasonResponse(world.getId(), world.getName(), world.getSeasonNumber(), world.getCreatedAt(),
                world.getSeasonEndsAt(), world.getEndedAt(), now, players, tribes, me, myTribe, PRIZES);
    }

    private static SeasonPlayer toPlayer(int place, Ranked r, Classification result) {
        String tag = r.tribeId() == null ? null : result.tribes().stream()
                .filter(t -> t.tribe().getId().equals(r.tribeId())).map(t -> t.tribe().getTag()).findFirst().orElse(null);
        return new SeasonPlayer(place, r.playerId(), r.player().getName(), tag, r.points(), playerTier(place).name());
    }

    @Transactional(readOnly = true)
    public AccountSeasonsResponse account(String authorizationHeader) {
        AppUser user = access.requireUser(authorizationHeader);
        AccountCosmetic chosen = cosmeticRepository.findById(user.getId()).orElse(null);
        Set<UUID> joined = playerRepository.findAllByUserId(user.getId()).stream().map(GamePlayer::getWorldId).collect(Collectors.toSet());
        List<OpenSeason> open = worldRepository.findAll().stream()
                .filter(w -> w.isSeason() && !w.isEnded() && !w.isPrivateWorld())
                .sorted(Comparator.comparing(GameWorld::getSeasonNumber).reversed())
                .map(w -> new OpenSeason(w.getId(), w.getName(), w.getSeasonNumber(), w.getSeasonEndsAt(), joined.contains(w.getId())))
                .toList();
        return new AccountSeasonsResponse(
                rewardRepository.findAllByUserIdOrderByEarnedAtDescKindAsc(user.getId()).stream().map(SeasonService::toReward).toList(),
                chosen == null ? null : chosen.getProfileFrameId(),
                chosen == null ? null : chosen.getCrestFrameId(),
                open);
    }

    @Transactional
    public AccountSeasonsResponse chooseFrames(String authorizationHeader, FramesRequest request) {
        AppUser user = access.requireUser(authorizationHeader);
        UUID profile = request == null ? null : request.profileFrameId();
        UUID crest = request == null ? null : request.crestFrameId();
        check(user, profile, Kind.PROFILE);
        check(user, crest, Kind.CREST);
        AccountCosmetic cosmetic = cosmeticRepository.findById(user.getId())
                .orElseGet(() -> AccountCosmetic.builder().userId(user.getId()).build());
        cosmetic.setProfileFrameId(profile);
        cosmetic.setCrestFrameId(crest);
        cosmeticRepository.save(cosmetic);
        return account(authorizationHeader);
    }

    private void check(AppUser user, UUID rewardId, Kind kind) {
        if (rewardId == null) {
            return;
        }
        AccountSeasonReward reward = rewardRepository.findById(rewardId)
                .filter(r -> r.getUserId().equals(user.getId()))
                .orElseThrow(() -> GameException.notFound("FRAME_NOT_FOUND", "Você não tem essa moldura."));
        if (reward.getKind() != kind) {
            throw GameException.badRequest("FRAME_KIND", kind == Kind.PROFILE
                    ? "Essa moldura é de brasão, não de perfil."
                    : "Essa moldura é de perfil, não de brasão.");
        }
    }

    /** The frames an account shows to others. */
    @Transactional(readOnly = true)
    public Frames framesOf(UUID userId) {
        AccountCosmetic chosen = cosmeticRepository.findById(userId).orElse(null);
        if (chosen == null) {
            return Frames.NONE;
        }
        return new Frames(frame(chosen.getProfileFrameId(), userId), frame(chosen.getCrestFrameId(), userId));
    }

    private Frame frame(UUID rewardId, UUID userId) {
        if (rewardId == null) {
            return null;
        }
        return rewardRepository.findById(rewardId)
                .filter(r -> r.getUserId().equals(userId))
                .map(r -> new Frame(r.getTier().name(), r.getSeasonNumber(), r.getWorldName(), r.getPlace()))
                .orElse(null);
    }

    private static RewardResponse toReward(AccountSeasonReward r) {
        return new RewardResponse(r.getId(), r.getKind().name(), r.getTier().name(), r.getSeasonNumber(), r.getWorldId(),
                r.getWorldName(), r.getPlace(), r.getPlayerName(), r.getTribeTag(), r.getEarnedAt());
    }
}
