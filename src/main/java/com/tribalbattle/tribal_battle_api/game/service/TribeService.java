package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos;
import com.tribalbattle.tribal_battle_api.game.rules.Achievement;
import com.tribalbattle.tribal_battle_api.game.rules.Crest;
import com.tribalbattle.tribal_battle_api.game.rules.Continent;
import com.tribalbattle.tribal_battle_api.game.rules.TribePermission;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.CargoRef;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeCargo;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.CreateTribeRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.InviteResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.MemberResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.MyTribeResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.BattleTotals;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.PlayerProfileResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.PlayerRankResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.RankingResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.RelationResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeRankResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeRef;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageSummary;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeInvite;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember.Role;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeRelation;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeInviteRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRelationRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository.PlayerScore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tribes (membership, invites, roles, diplomacy), rankings and public profiles.
 */
@Service
@RequiredArgsConstructor
public class TribeService {

    public static final int MAX_MEMBERS = 40;

    private final GameAccess access;
    private final SeasonService seasons;
    private final WordFilter wordFilter;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeInviteRepository inviteRepository;
    private final GameTribeRelationRepository relationRepository;
    private final com.tribalbattle.tribal_battle_api.game.repository.GameTribeProposalRepository proposalRepository;
    private final TribeWarService wars;
    private final TribePollService polls;
    private final FriendService friends;
    private final MessageService messageService;
    private final TribeChatLog tribeChat;
    private final TribeHistory history;
    private final TribeBonusSync bonusSync;
    private final GamePlayerFeatRepository featRepository;
    private final PointsHistoryService pointsHistory;
    private final WeeklyAwardService weeklyAwards;
    private final ConquestService conquests;
    private final com.tribalbattle.tribal_battle_api.game.repository.GameTribeApplicationRepository applicationRepository;
    private final com.tribalbattle.tribal_battle_api.game.repository.GamePlayerBlockRepository blockRepository;
    private final TribePermissions permissions;
    private final com.tribalbattle.tribal_battle_api.game.repository.GameTribeCargoRepository cargoRepository;

    // ------------------------------------------------------------- my tribe

    @Transactional(readOnly = true)
    public MyTribeResponse mine(String authorizationHeader, UUID worldId) {
        GamePlayer me = me(authorizationHeader, worldId);
        Optional<GameTribeMember> membership = memberRepository.findById(me.getId());
        List<InviteResponse> invites = inviteRepository.findAllByPlayerId(me.getId()).stream()
                .map(invite -> toInvite(invite, me))
                .toList();
        return new MyTribeResponse(
                membership.map(member -> tribe(member.getTribeId(), me)).orElse(null),
                membership.map(member -> member.getRole().name()).orElse(null),
                invites
        );
    }

    @Transactional
    public TribeResponse create(String authorizationHeader, UUID worldId, CreateTribeRequest request) {
        GamePlayer me = me(authorizationHeader, worldId);
        if (memberRepository.existsById(me.getId())) {
            throw GameException.conflict("TRIBE_ALREADY_MEMBER", "Saia da sua tribo atual antes de fundar outra.");
        }
        String tag = request.tag().trim().toUpperCase();
        String name = request.name().trim();
        if (tribeRepository.existsByWorldIdAndTagIgnoreCase(worldId, tag)) {
            throw GameException.conflict("TRIBE_TAG_TAKEN", "Esta sigla já está em uso.");
        }
        if (tribeRepository.existsByWorldIdAndNameIgnoreCase(worldId, name)) {
            throw GameException.conflict("TRIBE_NAME_TAKEN", "Este nome já está em uso.");
        }
        GameTribe tribe = tribeRepository.save(GameTribe.builder()
                .worldId(worldId)
                .name(name)
                .tag(tag)
                .description(request.description() == null ? "" : wordFilter.clean(request.description().trim()))
                .build());
        GameTribeMember founder = memberRepository.save(GameTribeMember.builder()
                .playerId(me.getId())
                .tribeId(tribe.getId())
                .role(Role.FOUNDER)
                .joinedAt(access.now())
                .build());
        inviteRepository.deleteAllByPlayerId(me.getId());
        closeApplications(me.getId());
        memberRepository.flush();
        syncBonuses(tribe.getWorldId(), List.of(me.getId()));
        // Your own line is not news to you.
        founder.setChatReadId(tribeChat.system(tribe.getId(), me.getName() + " fundou a tribo [" + tag + "]."));
        history.record(tribe.getId(), TribeHistory.Kind.FOUNDED, me.getName() + " fundou a tribo [" + tag + "] " + name + ".", me.getId());
        return tribe(tribe.getId(), me);
    }

    @Transactional
    public TribeResponse updateDescription(String authorizationHeader, UUID tribeId, String description) {
        Manager manager = member(authorizationHeader, tribeId, TribePermission.DESCRIPTION);
        manager.tribe().setDescription(description == null ? "" : wordFilter.clean(description.trim()));
        return tribe(tribeId, manager.player());
    }

    @Transactional
    public void disband(String authorizationHeader, UUID tribeId) {
        Manager manager = manager(authorizationHeader, tribeId);
        access.requireNotSitting();
        if (manager.member().getRole() != Role.FOUNDER) {
            throw GameException.conflict("TRIBE_FOUNDER_ONLY", "Só o fundador pode dissolver a tribo.");
        }
        delete(manager.tribe());
    }

    @Transactional
    public void leave(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = requireTribe(tribeId);
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        access.requireNotSitting();
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(candidate -> candidate.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER", "Você não é membro desta tribo."));
        memberRepository.delete(member);
        memberRepository.flush();
        syncBonuses(tribe.getWorldId(), List.of(me.getId()));

        List<GameTribeMember> rest = memberRepository.findAllByTribeId(tribeId);
        if (rest.isEmpty()) {
            delete(tribe);
            return;
        }
        if (member.getRole() == Role.FOUNDER) {
            // Hand the tribe to the oldest leader, or else the oldest member.
            GameTribeMember heir = rest.stream()
                    .min(Comparator.comparing((GameTribeMember m) -> m.getRole() == Role.LEADER ? 0 : 1)
                            .thenComparing(GameTribeMember::getJoinedAt))
                    .orElseThrow();
            heir.setRole(Role.FOUNDER);
        }
        tribeChat.system(tribeId, me.getName() + " saiu da tribo.");
        history.record(tribeId, TribeHistory.Kind.LEFT, me.getName() + " saiu da tribo.", me.getId());
        if (member.getRole() == Role.FOUNDER) {
            rest.stream().filter(m -> m.getRole() == Role.FOUNDER).findFirst()
                    .flatMap(m -> playerRepository.findById(m.getPlayerId()))
                    .ifPresent(heir -> {
                        tribeChat.system(tribeId, heir.getName() + " agora lidera a tribo como fundador.");
                        history.record(tribeId, TribeHistory.Kind.ROLE,
                                heir.getName() + " herdou a liderança da tribo como fundador.", heir.getId());
                    });
        }
    }

    // --------------------------------------------------------------- invites

    @Transactional
    public InviteResponse invite(String authorizationHeader, UUID tribeId, String playerName) {
        Manager manager = member(authorizationHeader, tribeId, TribePermission.RECRUIT);
        GamePlayer invitee = playerRepository.findByWorldIdAndNameIgnoreCase(manager.tribe().getWorldId(), playerName.trim())
                .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado."));
        if (memberRepository.findById(invitee.getId()).map(m -> m.getTribeId().equals(tribeId)).orElse(false)) {
            throw GameException.conflict("TRIBE_ALREADY_MEMBER", "Este jogador já é membro.");
        }
        if (inviteRepository.existsByTribeIdAndPlayerId(tribeId, invitee.getId())) {
            throw GameException.conflict("TRIBE_ALREADY_INVITED", "Este jogador já foi convidado.");
        }
        GameTribeInvite invite = inviteRepository.save(GameTribeInvite.builder()
                .tribeId(tribeId)
                .playerId(invitee.getId())
                .createdAt(access.now())
                .build());
        return toInvite(invite, invitee);
    }

    @Transactional
    public TribeResponse acceptInvite(String authorizationHeader, UUID inviteId) {
        GameTribeInvite invite = inviteRepository.findById(inviteId)
                .orElseThrow(() -> GameException.notFound("INVITE_NOT_FOUND", "Convite não encontrado."));
        GameTribe tribe = requireTribe(invite.getTribeId());
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        if (!invite.getPlayerId().equals(me.getId())) {
            throw GameException.notFound("INVITE_NOT_FOUND", "Convite não encontrado.");
        }
        if (memberRepository.existsById(me.getId())) {
            throw GameException.conflict("TRIBE_ALREADY_MEMBER", "Saia da sua tribo atual antes de entrar em outra.");
        }
        join(tribe, me);
        return tribe(tribe.getId(), me);
    }

    /**
     * Puts a player without a tribe into one, by invite or accepted application.
     * Their invites go away and their other applications close.
     */
    void join(GameTribe tribe, GamePlayer player) {
        if (memberRepository.countByTribeId(tribe.getId()) >= MAX_MEMBERS) {
            throw GameException.conflict("TRIBE_FULL", "A tribo está cheia.");
        }
        GameTribeMember member = memberRepository.save(GameTribeMember.builder()
                .playerId(player.getId())
                .tribeId(tribe.getId())
                .role(Role.MEMBER)
                .joinedAt(access.now())
                .build());
        inviteRepository.deleteAllByPlayerId(player.getId());
        closeApplications(player.getId());
        memberRepository.flush();
        syncBonuses(tribe.getWorldId(), List.of(player.getId()));
        // A newcomer starts at their own welcome line: older talk stays readable but is not "new".
        member.setChatReadId(tribeChat.system(tribe.getId(), player.getName() + " entrou na tribo. Boas-vindas!"));
        history.record(tribe.getId(), TribeHistory.Kind.JOINED, player.getName() + " entrou na tribo.", player.getId());
    }

    /** Pending applications of a player who just got a tribe: they are no longer needed. */
    private void closeApplications(UUID playerId) {
        var pending = applicationRepository.findAllByPlayerIdAndStatus(
                playerId, com.tribalbattle.tribal_battle_api.game.entity.GameTribeApplication.Status.PENDING);
        Instant now = access.now();
        pending.forEach(application -> {
            application.setStatus(com.tribalbattle.tribal_battle_api.game.entity.GameTribeApplication.Status.CLOSED);
            application.setDecidedAt(now);
        });
        applicationRepository.saveAll(pending);
    }

    /** Public tribe page, for callers that already resolved the viewer. */
    TribeResponse view(UUID tribeId, GamePlayer viewer) {
        return tribe(tribeId, viewer);
    }

    /** Declined by the invitee or withdrawn by a tribe manager. */
    @Transactional
    public void deleteInvite(String authorizationHeader, UUID inviteId) {
        GameTribeInvite invite = inviteRepository.findById(inviteId)
                .orElseThrow(() -> GameException.notFound("INVITE_NOT_FOUND", "Convite não encontrado."));
        GameTribe tribe = requireTribe(invite.getTribeId());
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        boolean manager = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(tribe.getId()) && permissions.has(m, TribePermission.RECRUIT))
                .isPresent();
        if (!invite.getPlayerId().equals(me.getId()) && !manager) {
            throw GameException.notFound("INVITE_NOT_FOUND", "Convite não encontrado.");
        }
        inviteRepository.delete(invite);
    }

    // --------------------------------------------------------------- members

    @Transactional
    public TribeResponse setRole(String authorizationHeader, UUID tribeId, UUID playerId, String role) {
        Manager manager = manager(authorizationHeader, tribeId);
        if (manager.member().getRole() != Role.FOUNDER) {
            throw GameException.conflict("TRIBE_FOUNDER_ONLY", "Só o fundador pode alterar cargos.");
        }
        GameTribeMember member = memberOf(tribeId, playerId);
        Role newRole;
        try {
            newRole = Role.valueOf(role.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("TRIBE_INVALID_ROLE", "Cargo inválido.");
        }
        if (member.getPlayerId().equals(manager.player().getId())) {
            throw GameException.badRequest("TRIBE_OWN_ROLE", "Você não pode alterar o próprio cargo.");
        }
        Role oldRole = member.getRole();
        if (newRole == Role.FOUNDER) {
            // Transfer foundership.
            manager.member().setRole(Role.LEADER);
        }
        member.setRole(newRole);
        if (oldRole != newRole) {
            String target = playerRepository.findById(playerId).map(GamePlayer::getName).orElse("?");
            String by = manager.player().getName();
            String text = switch (newRole) {
                case FOUNDER -> by + " passou a fundação da tribo para " + target + ".";
                case LEADER -> target + " foi promovido a líder por " + by + ".";
                case MEMBER -> target + " voltou a membro por decisão de " + by + ".";
            };
            history.record(tribeId, TribeHistory.Kind.ROLE, text, playerId);
            tribeChat.system(tribeId, text);
        }
        return tribe(tribeId, manager.player());
    }

    @Transactional
    public TribeResponse kick(String authorizationHeader, UUID tribeId, UUID playerId) {
        Manager manager = manager(authorizationHeader, tribeId);
        GameTribeMember member = memberOf(tribeId, playerId);
        if (member.getRole() == Role.FOUNDER
                || (member.getRole() == Role.LEADER && manager.member().getRole() != Role.FOUNDER)) {
            throw GameException.conflict("TRIBE_CANNOT_KICK", "Você não pode expulsar este membro.");
        }
        memberRepository.delete(member);
        memberRepository.flush();
        syncBonuses(manager.tribe().getWorldId(), List.of(playerId));
        playerRepository.findById(playerId).ifPresent(kicked -> {
            String text = kicked.getName() + " foi expulso da tribo por " + manager.player().getName() + ".";
            tribeChat.system(tribeId, text);
            history.record(tribeId, TribeHistory.Kind.KICKED, text, playerId);
        });
        return tribe(tribeId, manager.player());
    }

    // ------------------------------------------------------------- diplomacy

    @Transactional
    public TribeResponse setRelation(String authorizationHeader, UUID tribeId, UUID otherTribeId, String type) {
        Manager manager = member(authorizationHeader, tribeId, TribePermission.DIPLOMACY);
        GameTribe other = requireTribe(otherTribeId);
        if (other.getId().equals(tribeId) || !other.getWorldId().equals(manager.tribe().getWorldId())) {
            throw GameException.badRequest("TRIBE_INVALID_RELATION", "Relação inválida.");
        }
        Optional<GameTribeRelation> existing = relationRepository.findByTribeIdAndOtherTribeId(tribeId, otherTribeId);
        GameTribeRelation.Type before = existing.map(GameTribeRelation::getType).orElse(null);
        GameTribeRelation.Type after = null;
        if (type == null || type.isBlank() || type.equalsIgnoreCase("NONE")) {
            existing.ifPresent(relationRepository::delete);
        } else {
            GameTribeRelation.Type parsed;
            try {
                parsed = GameTribeRelation.Type.valueOf(type.trim().toUpperCase());
            } catch (IllegalArgumentException exception) {
                throw GameException.badRequest("TRIBE_INVALID_RELATION", "Relação inválida.");
            }
            GameTribeRelation relation = existing.orElseGet(() -> GameTribeRelation.builder()
                    .tribeId(tribeId)
                    .otherTribeId(otherTribeId)
                    .build());
            relation.setType(parsed);
            relationRepository.save(relation);
            after = parsed;
        }
        relationRepository.flush();
        if (before != after) {
            String by = manager.player().getName();
            String other_ = "[" + other.getTag() + "]";
            String text = after == null
                    ? by + " encerrou a relação " + relationLabel(before) + " com " + other_ + "."
                    : by + " marcou " + other_ + " como " + relationLabel(after) + ".";
            history.record(tribeId, TribeHistory.Kind.RELATION, text, manager.player().getId());
            history.record(otherTribeId, TribeHistory.Kind.RELATION, after == null
                    ? "[" + manager.tribe().getTag() + "] encerrou a relação " + relationLabel(before) + " com a tribo."
                    : "[" + manager.tribe().getTag() + "] marcou a tribo como " + relationLabel(after) + ".", null);
        }
        return tribe(tribeId, manager.player());
    }

    // ------------------------------------------------------- public pages

    @Transactional(readOnly = true)
    public TribeResponse publicTribe(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = requireTribe(tribeId);
        GamePlayer viewer = me(authorizationHeader, tribe.getWorldId());
        return tribe(tribeId, viewer);
    }

    @Transactional(readOnly = true)
    public PlayerProfileResponse player(String authorizationHeader, UUID playerId) {
        GamePlayer player = playerRepository.findById(playerId)
                .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado."));
        GamePlayer viewer = me(authorizationHeader, player.getWorldId());
        List<VillageSummary> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(playerId).stream()
                .map(v -> new VillageSummary(v.getId(), v.getName(), v.getX(), v.getY(), v.getPoints()))
                .toList();
        TribeRef tribe = memberRepository.findById(playerId)
                .flatMap(member -> tribeRepository.findById(member.getTribeId()))
                .map(t -> new TribeRef(t.getId(), t.getName(), t.getTag()))
                .orElse(null);
        int rank = rankOf(player);
        int points = villages.stream().mapToInt(VillageSummary::points).sum();
        BattleTotals battle = featRepository.totalsOf(playerId)
                .map(t -> new BattleTotals(nz(t.getAttack()), nz(t.getDefense()), nz(t.getLoot()), nz(t.getConquests())))
                .orElse(new BattleTotals(0, 0, 0, 0));
        return new PlayerProfileResponse(
                player.getId(),
                player.getName(),
                tribe,
                points,
                rank,
                villages,
                pointsHistory.history(playerId, access.now(), points, villages.size()),
                battle,
                crestOf(player),
                player.getMotto(),
                player.getAbout(),
                Achievement.titleOf(player.getTitle()),
                weeklyAwards.trophies(player.getId()),
                conquests.history(player.getId()),
                viewer.getId().equals(player.getId()),
                blockRepository.existsByPlayerIdAndBlockedId(viewer.getId(), player.getId()),
                seasons.framesOf(player.getUserId()),
                friends.status(viewer, player.getId()),
                player.featured()
        );
    }

    private static String relationLabel(GameTribeRelation.Type type) {
        return switch (type) {
            case ALLY -> "aliada";
            case NAP -> "pacto de não agressão";
            case ENEMY -> "inimiga";
        };
    }

    private static long nz(Long value) {
        return value == null ? 0 : value;
    }

    @Transactional(readOnly = true)
    public RankingResponse ranking(String authorizationHeader, UUID worldId) {
        return ranking(authorizationHeader, worldId, null);
    }

    @Transactional(readOnly = true)
    public RankingResponse ranking(String authorizationHeader, UUID worldId, String continentText) {
        GamePlayer me = me(authorizationHeader, worldId);
        return ranking(worldId, continentText, me.getId());
    }

    /** The ranking as anyone sees it, without "me" marks; for the public pages. */
    @Transactional(readOnly = true)
    public RankingResponse publicRanking(UUID worldId) {
        return ranking(worldId, null, null);
    }

    private RankingResponse ranking(UUID worldId, String continentText, UUID meId) {
        Integer continent = null;
        if (continentText != null && !continentText.isBlank()) {
            continent = Continent.parse(continentText);
            if (continent == null) {
                throw GameException.badRequest("CONTINENT_INVALID", "Continente inválido. Use algo como K45.");
            }
        }
        List<GameVillageRepository.VillagePoints> all = villageRepository.villagePoints(worldId);
        List<String> continents = all.stream()
                .filter(v -> v.getPlayerId() != null)
                .map(v -> Continent.of(v.getX(), v.getY()))
                .distinct().sorted().map(Continent::label).toList();
        List<Score> scores;
        if (continent == null) {
            scores = villageRepository.playerScores(worldId).stream()
                    .map(s -> new Score(s.getPlayerId(), s.getPoints(), s.getVillages())).toList();
        } else {
            int wanted = continent;
            Map<UUID, long[]> sums = new HashMap<>();
            all.stream()
                    .filter(v -> v.getPlayerId() != null && Continent.of(v.getX(), v.getY()) == wanted)
                    .forEach(v -> {
                        long[] sum = sums.computeIfAbsent(v.getPlayerId(), id -> new long[2]);
                        sum[0] += v.getPoints();
                        sum[1] += 1;
                    });
            scores = sums.entrySet().stream()
                    .map(e -> new Score(e.getKey(), e.getValue()[0], e.getValue()[1]))
                    .sorted(Comparator.comparingLong(Score::points).reversed())
                    .toList();
        }
        Map<UUID, GamePlayer> players = playerRepository.findAllById(scores.stream().map(Score::playerId).toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        Map<UUID, GameTribeMember> members = memberRepository.findAllByPlayerIdIn(players.keySet()).stream()
                .collect(Collectors.toMap(GameTribeMember::getPlayerId, Function.identity()));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));

        List<PlayerRankResponse> playerRanks = new ArrayList<>();
        Map<UUID, long[]> tribeTotals = new HashMap<>();
        int position = 0;
        for (Score score : scores) {
            position++;
            GamePlayer player = players.get(score.playerId());
            GameTribeMember member = members.get(score.playerId());
            GameTribe tribe = member == null ? null : tribes.get(member.getTribeId());
            playerRanks.add(new PlayerRankResponse(
                    position,
                    player.getId(),
                    player.getName(),
                    tribe == null ? null : new TribeRef(tribe.getId(), tribe.getName(), tribe.getTag()),
                    score.points(),
                    score.villages(),
                    player.getId().equals(meId),
                    crestOf(player),
                    Achievement.titleOf(player.getTitle())
            ));
            if (tribe != null) {
                long[] totals = tribeTotals.computeIfAbsent(tribe.getId(), id -> new long[3]);
                totals[0] += score.points();
                totals[1] += score.villages();
                totals[2] += 1;
            }
        }

        UUID myTribe = meId == null ? null : memberRepository.findById(meId).map(GameTribeMember::getTribeId).orElse(null);
        List<Map.Entry<UUID, long[]>> ordered = tribeTotals.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0]))
                .toList();
        List<TribeRankResponse> tribeRanks = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++) {
            GameTribe tribe = tribes.get(ordered.get(i).getKey());
            long[] totals = ordered.get(i).getValue();
            tribeRanks.add(new TribeRankResponse(i + 1, tribe.getId(), tribe.getName(), tribe.getTag(),
                    totals[0], totals[2], totals[1], tribe.getId().equals(myTribe), tribeCrest(tribe)));
        }
        return new RankingResponse(playerRanks, tribeRanks, continent == null ? null : Continent.label(continent), continents);
    }

    private record Score(UUID playerId, long points, long villages) {
    }

    // --------------------------------------------------------------- helpers

    /** Tribe id and relation type, seen from {@code viewer}'s tribe, for every given player. */
    @Transactional(readOnly = true)
    public Map<UUID, PlayerAffiliation> affiliations(GamePlayer viewer, java.util.Collection<UUID> playerIds) {
        Map<UUID, GameTribeMember> members = memberRepository.findAllByPlayerIdIn(playerIds).stream()
                .collect(Collectors.toMap(GameTribeMember::getPlayerId, Function.identity()));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllById(members.values().stream().map(GameTribeMember::getTribeId).distinct().toList())
                .stream().collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        UUID myTribe = memberRepository.findById(viewer.getId()).map(GameTribeMember::getTribeId).orElse(null);
        Map<UUID, GameTribeRelation.Type> relations = myTribe == null
                ? Map.of()
                : relationRepository.findAllByTribeId(myTribe).stream()
                        .collect(Collectors.toMap(GameTribeRelation::getOtherTribeId, GameTribeRelation::getType));

        Map<UUID, PlayerAffiliation> result = new HashMap<>();
        for (UUID playerId : playerIds) {
            GameTribeMember member = members.get(playerId);
            GameTribe tribe = member == null ? null : tribes.get(member.getTribeId());
            String relation = null;
            if (tribe != null && myTribe != null) {
                relation = tribe.getId().equals(myTribe) ? "TRIBE" : Optional.ofNullable(relations.get(tribe.getId())).map(Enum::name).orElse(null);
            }
            result.put(playerId, new PlayerAffiliation(tribe == null ? null : tribe.getId(), tribe == null ? null : tribe.getTag(), relation));
        }
        return result;
    }

    public record PlayerAffiliation(UUID tribeId, String tribeTag, String relation) {
    }

    private record Manager(GamePlayer player, GameTribe tribe, GameTribeMember member) {
    }

    private void syncBonuses(UUID worldId, List<UUID> playerIds) {
        bonusSync.refresh(access.requireWorld(worldId), playerIds, access.now());
    }

    private Manager manager(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = requireTribe(tribeId);
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER", "Você não é membro desta tribo."));
        if (!member.canManage()) {
            throw GameException.conflict("TRIBE_NOT_LEADER", "Apenas líderes podem fazer isso.");
        }
        return new Manager(me, tribe, member);
    }

    /** A member whose cargo (or leadership) allows {@code permission}. */
    private Manager member(String authorizationHeader, UUID tribeId, TribePermission permission) {
        GameTribe tribe = requireTribe(tribeId);
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER", "Você não é membro desta tribo."));
        permissions.require(member, permission);
        return new Manager(me, tribe, member);
    }

    private GameTribeMember memberOf(UUID tribeId, UUID playerId) {
        return memberRepository.findById(playerId)
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_MEMBER_NOT_FOUND", "Membro não encontrado."));
    }

    public static ProfileDtos.CrestDto tribeCrest(GameTribe tribe) {
        return ProfileDtos.CrestDto.of(Crest.parseTribe(tribe.getCrest(), tribe.getId()));
    }

    @Transactional
    public TribeResponse updateCrest(String authorizationHeader, UUID tribeId, ProfileDtos.CrestRequest request) {
        Manager manager = member(authorizationHeader, tribeId, TribePermission.DESCRIPTION);
        Crest crest = request == null ? null
                : Crest.of(request.shape(), request.field(), request.pattern(), request.accent(), request.symbol(), request.symbolColor());
        if (crest == null) {
            throw GameException.badRequest("TRIBE_CREST", "Brasão inválido.");
        }
        String formatted = crest.format();
        if (!formatted.equals(manager.tribe().getCrest())) {
            manager.tribe().setCrest(formatted);
            tribeChat.system(tribeId, manager.player().getName() + " mudou o brasão da tribo.");
        }
        return tribe(tribeId, manager.player());
    }

    static ProfileDtos.CrestDto crestOf(GamePlayer player) {
        return ProfileDtos.CrestDto.of(Crest.parse(player.getCrest(), player.getId()));
    }

    private GamePlayer me(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        return access.requirePlayer(user, worldId);
    }

    private GameTribe requireTribe(UUID tribeId) {
        return tribeRepository.findById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
    }

    private void delete(GameTribe tribe) {
        wars.dissolved(tribe.getId());
        polls.forget(tribe.getId());
        messageService.deleteForum(tribe.getId());
        List<GameTribeMember> members = memberRepository.findAllByTribeId(tribe.getId());
        memberRepository.deleteAll(members);
        memberRepository.flush();
        syncBonuses(tribe.getWorldId(), members.stream().map(GameTribeMember::getPlayerId).toList());
        inviteRepository.deleteAllByTribeId(tribe.getId());
        relationRepository.deleteAllByTribeId(tribe.getId());
        relationRepository.deleteAllByOtherTribeId(tribe.getId());
        proposalRepository.deleteAllByTribeId(tribe.getId());
        proposalRepository.deleteAllByOtherTribeId(tribe.getId());
        tribeRepository.delete(tribe);
    }

    private int rankOf(GamePlayer player) {
        List<PlayerScore> scores = villageRepository.playerScores(player.getWorldId());
        for (int i = 0; i < scores.size(); i++) {
            if (scores.get(i).getPlayerId().equals(player.getId())) {
                return i + 1;
            }
        }
        return scores.size() + 1;
    }

    private TribeResponse tribe(UUID tribeId, GamePlayer viewer) {
        GameTribe tribe = requireTribe(tribeId);
        List<GameTribeMember> members = memberRepository.findAllByTribeId(tribeId);
        Map<UUID, GamePlayer> players = playerRepository.findAllById(members.stream().map(GameTribeMember::getPlayerId).toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        Map<UUID, PlayerScore> scores = villageRepository.playerScores(tribe.getWorldId()).stream()
                .collect(Collectors.toMap(PlayerScore::getPlayerId, Function.identity()));
        Map<UUID, GameTribeCargo> cargos = cargoRepository.findAllByTribeIdOrderByCreatedAtAscNameAsc(tribeId).stream()
                .collect(Collectors.toMap(GameTribeCargo::getId, Function.identity()));

        List<MemberResponse> memberList = members.stream()
                .map(member -> {
                    PlayerScore score = scores.get(member.getPlayerId());
                    return new MemberResponse(
                            member.getPlayerId(),
                            players.get(member.getPlayerId()).getName(),
                            member.getRole().name(),
                            score == null ? 0 : score.getPoints(),
                            score == null ? 0 : score.getVillages(),
                            member.getJoinedAt(),
                            crestOf(players.get(member.getPlayerId())),
                            Achievement.titleOf(players.get(member.getPlayerId()).getTitle()),
                            member.getCargoId() == null || !cargos.containsKey(member.getCargoId()) ? null
                                    : new CargoRef(member.getCargoId(), cargos.get(member.getCargoId()).getName())
                    );
                })
                .sorted(Comparator.comparingLong(MemberResponse::points).reversed())
                .toList();

        boolean isMember = members.stream().anyMatch(m -> m.getPlayerId().equals(viewer.getId()));
        GameTribeMember viewerMember = members.stream().filter(m -> m.getPlayerId().equals(viewer.getId())).findFirst().orElse(null);
        boolean canManage = viewerMember != null && viewerMember.canManage();
        java.util.Set<TribePermission> granted = permissions.of(viewerMember);
        boolean canRecruit = granted.contains(TribePermission.RECRUIT);

        List<RelationResponse> relations = List.of();
        List<InviteResponse> invites = List.of();
        if (isMember) {
            Map<UUID, GameTribe> others = tribeRepository.findAllByWorldId(tribe.getWorldId()).stream()
                    .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
            relations = relationRepository.findAllByTribeId(tribeId).stream()
                    .filter(r -> others.containsKey(r.getOtherTribeId()))
                    .map(r -> {
                        GameTribe other = others.get(r.getOtherTribeId());
                        return new RelationResponse(new TribeRef(other.getId(), other.getName(), other.getTag()), r.getType().name());
                    })
                    .toList();
        }
        if (canRecruit) {
            invites = inviteRepository.findAllByTribeId(tribeId).stream()
                    .map(invite -> toInvite(invite, playerRepository.findById(invite.getPlayerId()).orElseThrow()))
                    .toList();
        }
        return new TribeResponse(
                tribe.getId(),
                tribe.getName(),
                tribe.getTag(),
                tribe.getDescription(),
                memberList.stream().mapToLong(MemberResponse::points).sum(),
                memberList,
                relations,
                invites,
                isMember,
                canManage,
                tribe.isRecruiting(),
                tribe.getRecruitText(),
                canRecruit ? applicationRepository.countByTribeIdAndStatus(tribeId,
                        com.tribalbattle.tribal_battle_api.game.entity.GameTribeApplication.Status.PENDING) : 0,
                granted.stream().map(Enum::name).toList(),
                tribeCrest(tribe)
        );
    }

    private InviteResponse toInvite(GameTribeInvite invite, GamePlayer invitee) {
        GameTribe tribe = requireTribe(invite.getTribeId());
        return new InviteResponse(
                invite.getId(),
                new TribeRef(tribe.getId(), tribe.getName(), tribe.getTag()),
                invitee.getId(),
                invitee.getName(),
                invite.getCreatedAt()
        );
    }
}
