package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.SupportRequestDtos.IncomingAttack;
import com.tribalbattle.tribal_battle_api.game.dto.SupportRequestDtos.RequestVillage;
import com.tribalbattle.tribal_battle_api.game.dto.SupportRequestDtos.SupportComing;
import com.tribalbattle.tribal_battle_api.game.dto.SupportRequestDtos.SupportRequestResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SupportRequestDtos.SupportRequestsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameSupport;
import com.tribalbattle.tribal_battle_api.game.entity.GameSupportRequest;
import com.tribalbattle.tribal_battle_api.game.entity.GameSupportRequest.Status;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSupportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSupportRequestRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Members asking their tribe to defend a village, and the tribe answering. */
@Service
@RequiredArgsConstructor
public class SupportRequestService {

    /** Open requests per player. */
    public static final int MAX_OPEN = 5;

    /** A request with no attack coming closes this long after it was made or its last attack landed. */
    public static final Duration QUIET = Duration.ofMinutes(30);

    private final GameAccess access;
    private final GameSupportRequestRepository requestRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameVillageRepository villageRepository;
    private final GamePlayerRepository playerRepository;
    private final GameCommandRepository commandRepository;
    private final GameSupportRepository supportRepository;
    private final TribeService tribeService;
    private final TribeChatLog tribeChat;
    private final TribePermissions permissions;
    private final com.tribalbattle.tribal_battle_api.push.PushService push;
    private final com.tribalbattle.tribal_battle_api.realtime.RealtimeHub realtime;

    @Transactional
    public SupportRequestsResponse list(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GamePlayer me = access.requirePlayer(user, worldId);
        return listFor(me);
    }

    @Transactional
    public SupportRequestsResponse request(String authorizationHeader, UUID villageId, String note) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GamePlayer me = context.player();
        GameTribeMember member = memberRepository.findById(me.getId())
                .orElseThrow(() -> GameException.conflict("SUPPORT_NO_TRIBE", "Entre numa tribo para pedir apoio."));
        String clean = note == null ? "" : note.strip();
        Optional<GameSupportRequest> existing = requestRepository.findFirstByVillageIdAndStatus(villageId, Status.OPEN)
                .filter(r -> r.getTribeId().equals(member.getTribeId()));
        if (existing.isPresent()) {
            // Asking again just updates the note.
            existing.get().setNote(clean.isEmpty() ? null : clean);
            return listFor(me);
        }
        expire(member.getTribeId(), context.now());
        if (requestRepository.countByPlayerIdAndStatus(me.getId(), Status.OPEN) >= MAX_OPEN) {
            throw GameException.conflict("SUPPORT_REQUEST_LIMIT",
                    "Você já tem " + MAX_OPEN + " pedidos de apoio abertos. Feche um antes de pedir outro.");
        }
        requestRepository.save(GameSupportRequest.builder()
                .tribeId(member.getTribeId())
                .playerId(me.getId())
                .villageId(villageId)
                .note(clean.isEmpty() ? null : clean)
                .status(Status.OPEN)
                .createdAt(context.now())
                .build());
        GameVillage village = context.village();
        long attacks = commandRepository.findByTargetVillageIdInAndTypeOrderByArrivesAtAsc(
                List.of(villageId), CommandType.ATTACK, PageRequest.of(0, 200)).size();
        tribeChat.system(member.getTribeId(), me.getName() + " pede apoio para " + village.getName()
                + " (" + village.getX() + "|" + village.getY() + ")"
                + (attacks > 0 ? ", com " + attacks + (attacks == 1 ? " ataque chegando" : " ataques chegando") : "")
                + (clean.isEmpty() ? "." : ": " + clean));
        List<UUID> others = memberRepository.findAllByTribeId(member.getTribeId()).stream()
                .map(GameTribeMember::getPlayerId).filter(id -> !id.equals(me.getId())).toList();
        realtime.toPlayers(others, "support", java.util.Map.of("villageId", villageId));
        push.notifyAll(playerRepository.findAllById(others).stream().map(GamePlayer::getUserId).distinct().toList(),
                com.tribalbattle.tribal_battle_api.push.PushKind.SUPPORT,
                me.getName() + " pede apoio",
                village.getName() + " (" + village.getX() + "|" + village.getY() + ")"
                        + (attacks > 0 ? ", " + attacks + (attacks == 1 ? " ataque chegando" : " ataques chegando") : "")
                        + (clean.isEmpty() ? "" : ": " + clean),
                "/mundo/" + village.getWorldId() + "?ir=tribo");
        return listFor(me);
    }

    @Transactional
    public SupportRequestsResponse close(String authorizationHeader, UUID requestId) {
        AppUser user = access.requireUser(authorizationHeader);
        GameSupportRequest request = requestRepository.findById(requestId)
                .filter(r -> r.getStatus() == Status.OPEN)
                .orElseThrow(SupportRequestService::notFound);
        GameVillage village = villageRepository.findById(request.getVillageId()).orElseThrow(SupportRequestService::notFound);
        GamePlayer me = access.requirePlayer(user, village.getWorldId());
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(request.getTribeId()))
                .orElseThrow(SupportRequestService::notFound);
        if (!request.getPlayerId().equals(me.getId()) && !permissions.has(member, com.tribalbattle.tribal_battle_api.game.rules.TribePermission.SUPPORT)) {
            throw GameException.conflict("SUPPORT_REQUEST_NOT_YOURS", "Só o dono da aldeia ou quem tem permissão pode fechar o pedido.");
        }
        request.setStatus(Status.CLOSED);
        request.setClosedBy(me.getName());
        request.setClosedAt(access.now());
        return listFor(me);
    }

    // --------------------------------------------------------------- helpers

    private SupportRequestsResponse listFor(GamePlayer me) {
        GameTribeMember member = memberRepository.findById(me.getId()).orElse(null);
        if (member == null) {
            return new SupportRequestsResponse(false, MAX_OPEN, List.of());
        }
        Instant now = access.now();
        List<GameSupportRequest> open = expire(member.getTribeId(), now);
        if (open.isEmpty()) {
            return new SupportRequestsResponse(true, MAX_OPEN, List.of());
        }
        List<UUID> villageIds = open.stream().map(GameSupportRequest::getVillageId).toList();
        List<GameCommand> attacks = commandRepository.findByTargetVillageIdInAndTypeOrderByArrivesAtAsc(
                villageIds, CommandType.ATTACK, PageRequest.of(0, 500));
        List<GameCommand> supports = commandRepository.findByTargetVillageIdInAndTypeOrderByArrivesAtAsc(
                villageIds, CommandType.SUPPORT, PageRequest.of(0, 500));
        Set<UUID> needed = new HashSet<>(villageIds);
        attacks.forEach(c -> needed.add(c.getSourceVillageId()));
        supports.forEach(c -> needed.add(c.getSourceVillageId()));
        Map<UUID, GameVillage> villages = villageRepository.findAllById(needed).stream()
                .collect(Collectors.toMap(GameVillage::getId, Function.identity()));
        Set<UUID> playerIds = villages.values().stream().map(GameVillage::getPlayerId)
                .filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        open.forEach(r -> playerIds.add(r.getPlayerId()));
        Map<UUID, GamePlayer> players = playerRepository.findAllById(playerIds).stream()
                .collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        Map<UUID, TribeService.PlayerAffiliation> tribes = tribeService.affiliations(me, playerIds);

        boolean canCloseOthers = permissions.has(member, com.tribalbattle.tribal_battle_api.game.rules.TribePermission.SUPPORT);
        List<SupportRequestResponse> result = new ArrayList<>();
        for (GameSupportRequest request : open) {
            GameVillage village = villages.get(request.getVillageId());
            List<IncomingAttack> incoming = attacks.stream()
                    .filter(c -> c.getTargetVillageId().equals(village.getId()))
                    .map(c -> {
                        GameVillage source = villages.get(c.getSourceVillageId());
                        UUID attackerId = source == null ? null : source.getPlayerId();
                        GamePlayer attacker = attackerId == null ? null : players.get(attackerId);
                        TribeService.PlayerAffiliation affiliation = attackerId == null ? null : tribes.get(attackerId);
                        return new IncomingAttack(c.getId(), attackerId,
                                attacker == null ? "Bárbaros" : attacker.getName(),
                                affiliation == null ? null : affiliation.tribeTag(),
                                source == null ? "?" : source.getName(),
                                source == null ? 0 : source.getX(), source == null ? 0 : source.getY(),
                                c.getArrivesAt(), c.getLabel());
                    })
                    .toList();
            List<SupportComing> coming = supports.stream()
                    .filter(c -> c.getTargetVillageId().equals(village.getId()))
                    .map(c -> {
                        GameVillage source = villages.get(c.getSourceVillageId());
                        GamePlayer sender = source == null || source.getPlayerId() == null ? null : players.get(source.getPlayerId());
                        return new SupportComing(sender == null ? "?" : sender.getName(), c.getArrivesAt(),
                                c.getUnits().values().stream().mapToInt(Integer::intValue).sum());
                    })
                    .toList();
            Map<UnitType, Integer> defenders = new EnumMap<>(UnitType.class);
            village.getUnits().forEach((unit, amount) -> defenders.merge(unit, amount, Integer::sum));
            int stationed = 0;
            for (GameSupport support : supportRepository.findAllByHostVillageId(village.getId())) {
                for (var entry : support.getUnits().entrySet()) {
                    defenders.merge(entry.getKey(), entry.getValue(), Integer::sum);
                    stationed += entry.getValue();
                }
            }
            Map<String, Integer> shown = new LinkedHashMap<>();
            defenders.forEach((unit, amount) -> {
                if (amount > 0) {
                    shown.put(unit.name(), amount);
                }
            });
            boolean mine = request.getPlayerId().equals(me.getId());
            GamePlayer owner = players.get(request.getPlayerId());
            result.add(new SupportRequestResponse(request.getId(), request.getPlayerId(),
                    owner == null ? "?" : owner.getName(),
                    new RequestVillage(village.getId(), village.getName(), village.getX(), village.getY()),
                    request.getNote(), request.getCreatedAt(), incoming, shown, stationed, coming, mine,
                    mine || canCloseOthers));
        }
        // The most urgent first: the next attack to land, then the oldest request.
        result.sort((a, b) -> {
            Instant ta = a.attacks().isEmpty() ? Instant.MAX : a.attacks().get(0).arrivesAt();
            Instant tb = b.attacks().isEmpty() ? Instant.MAX : b.attacks().get(0).arrivesAt();
            int byAttack = ta.compareTo(tb);
            return byAttack != 0 ? byAttack : a.createdAt().compareTo(b.createdAt());
        });
        return new SupportRequestsResponse(true, MAX_OPEN, result);
    }

    /**
     * Closes the tribe's requests that are no longer needed and returns the ones still open.
     * A request goes stale when its village changed hands or its owner left the tribe, and is
     * resolved once nothing has been coming at it for {@link #QUIET}.
     */
    private List<GameSupportRequest> expire(UUID tribeId, Instant now) {
        List<GameSupportRequest> open = requestRepository.findAllByTribeIdAndStatusOrderByCreatedAtAsc(tribeId, Status.OPEN);
        if (open.isEmpty()) {
            return open;
        }
        Map<UUID, GameVillage> villages = villageRepository.findAllById(
                        open.stream().map(GameSupportRequest::getVillageId).toList()).stream()
                .collect(Collectors.toMap(GameVillage::getId, Function.identity()));
        Set<UUID> members = memberRepository.findAllByTribeId(tribeId).stream()
                .map(GameTribeMember::getPlayerId).collect(Collectors.toSet());
        Map<UUID, Instant> lastArrival = new HashMap<>();
        commandRepository.findByTargetVillageIdInAndTypeOrderByArrivesAtAsc(villages.keySet(), CommandType.ATTACK,
                PageRequest.of(0, 500)).forEach(c -> lastArrival.merge(c.getTargetVillageId(), c.getArrivesAt(),
                (a, b) -> a.isAfter(b) ? a : b));
        List<GameSupportRequest> stillOpen = new ArrayList<>();
        for (GameSupportRequest request : open) {
            GameVillage village = villages.get(request.getVillageId());
            if (village == null || !request.getPlayerId().equals(village.getPlayerId()) || !members.contains(request.getPlayerId())) {
                closeAs(request, Status.STALE, now);
            } else if (lastArrival.containsKey(village.getId())) {
                request.setLastAttackAt(lastArrival.get(village.getId()));
                stillOpen.add(request);
            } else if (quietSince(request).plus(QUIET).isBefore(now)) {
                closeAs(request, Status.RESOLVED, now);
            } else {
                stillOpen.add(request);
            }
        }
        return stillOpen;
    }

    /** When the last attack seen landed, or else when the request was made. */
    private static Instant quietSince(GameSupportRequest request) {
        Instant lastHit = request.getLastAttackAt();
        return lastHit != null && lastHit.isAfter(request.getCreatedAt()) ? lastHit : request.getCreatedAt();
    }

    private static void closeAs(GameSupportRequest request, Status status, Instant now) {
        request.setStatus(status);
        request.setClosedAt(now);
    }

    private static GameException notFound() {
        return GameException.notFound("SUPPORT_REQUEST_NOT_FOUND", "Pedido de apoio não encontrado.");
    }
}
