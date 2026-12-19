package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.ApplicationResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.MyApplication;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.RecruitingResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.RecruitingTribe;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.TribeApplicationsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeRef;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeApplication;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeApplication.Status;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeApplicationRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository.PlayerScore;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Tribes open to applications, and the applications of players without a tribe.
 */
@Service
@RequiredArgsConstructor
public class TribeApplicationService {

    /** Open applications a player may have at once. */
    public static final int MAX_PENDING = 3;
    private static final int HISTORY = 10;

    private final GameAccess access;
    private final TribeService tribeService;
    private final GamePlayerRepository playerRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeApplicationRepository applicationRepository;
    private final GameVillageRepository villageRepository;
    private final TribeHistory history;
    private final TribePermissions permissions;

    // -------------------------------------------------------------- leaders

    @Transactional
    public TribeResponse setRecruiting(String authorizationHeader, UUID tribeId, boolean recruiting, String text) {
        Leader leader = leader(authorizationHeader, tribeId);
        String clean = text == null ? "" : text.strip();
        if (leader.tribe().isRecruiting() != recruiting) {
            history.record(tribeId, TribeHistory.Kind.RECRUITING, leader.player().getName()
                    + (recruiting ? " abriu a tribo para candidaturas." : " fechou a tribo para candidaturas."), leader.player().getId());
        }
        leader.tribe().setRecruiting(recruiting);
        leader.tribe().setRecruitText(clean.isEmpty() ? null : clean);
        tribeRepository.save(leader.tribe());
        return tribeService.view(tribeId, leader.player());
    }

    @Transactional(readOnly = true)
    public TribeApplicationsResponse pending(String authorizationHeader, UUID tribeId) {
        return pendingOf(leader(authorizationHeader, tribeId).tribe());
    }

    @Transactional
    public TribeApplicationsResponse accept(String authorizationHeader, UUID applicationId) {
        GameTribeApplication application = requireApplication(applicationId);
        Leader leader = leader(authorizationHeader, application.getTribeId());
        requirePending(application);
        GamePlayer applicant = playerRepository.findById(application.getPlayerId()).orElseThrow(TribeApplicationService::notFound);
        if (memberRepository.existsById(applicant.getId())) {
            close(application, Status.CLOSED, null, null);
            throw GameException.conflict("APPLICATION_STALE", applicant.getName() + " já entrou em outra tribo.");
        }
        tribeService.join(leader.tribe(), applicant);
        // join closed every pending application of the applicant; this one was accepted.
        close(application, Status.ACCEPTED, null, leader.player().getName());
        return pendingOf(leader.tribe());
    }

    @Transactional
    public TribeApplicationsResponse decline(String authorizationHeader, UUID applicationId, String answer) {
        GameTribeApplication application = requireApplication(applicationId);
        Leader leader = leader(authorizationHeader, application.getTribeId());
        requirePending(application);
        String clean = answer == null ? "" : answer.strip();
        close(application, Status.DECLINED, clean.isEmpty() ? null : clean, leader.player().getName());
        return pendingOf(leader.tribe());
    }

    // ----------------------------------------------------------- applicants

    @Transactional(readOnly = true)
    public RecruitingResponse recruiting(String authorizationHeader, UUID worldId) {
        return recruitingFor(me(authorizationHeader, worldId));
    }

    @Transactional
    public RecruitingResponse apply(String authorizationHeader, UUID tribeId, String message) {
        GameTribe tribe = tribeRepository.findById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        if (memberRepository.existsById(me.getId())) {
            throw GameException.conflict("APPLICATION_IN_TRIBE", "Você já tem uma tribo. Saia dela antes de se candidatar.");
        }
        if (!tribe.isRecruiting()) {
            throw GameException.conflict("TRIBE_NOT_RECRUITING", "Esta tribo não está recebendo candidaturas.");
        }
        if (applicationRepository.existsByTribeIdAndPlayerIdAndStatus(tribeId, me.getId(), Status.PENDING)) {
            throw GameException.conflict("APPLICATION_EXISTS", "Você já se candidatou a esta tribo.");
        }
        if (applicationRepository.countByPlayerIdAndStatus(me.getId(), Status.PENDING) >= MAX_PENDING) {
            throw GameException.conflict("APPLICATION_LIMIT",
                    "Você pode ter no máximo " + MAX_PENDING + " candidaturas abertas. Retire uma para mandar outra.");
        }
        if (memberRepository.countByTribeId(tribeId) >= TribeService.MAX_MEMBERS) {
            throw GameException.conflict("TRIBE_FULL", "A tribo está cheia.");
        }
        String clean = message == null ? "" : message.strip();
        applicationRepository.save(GameTribeApplication.builder()
                .tribeId(tribeId)
                .playerId(me.getId())
                .message(clean.isEmpty() ? null : clean)
                .status(Status.PENDING)
                .createdAt(access.now())
                .build());
        return recruitingFor(me);
    }

    @Transactional
    public RecruitingResponse withdraw(String authorizationHeader, UUID applicationId) {
        GameTribeApplication application = requireApplication(applicationId);
        GameTribe tribe = tribeRepository.findById(application.getTribeId()).orElseThrow(TribeApplicationService::notFound);
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        if (!application.getPlayerId().equals(me.getId())) {
            throw notFound();
        }
        requirePending(application);
        close(application, Status.WITHDRAWN, null, null);
        return recruitingFor(me);
    }

    // -------------------------------------------------------------- helpers

    private record Leader(GamePlayer player, GameTribe tribe) {
    }

    private Leader leader(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = tribeRepository.findById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER", "Você não é membro desta tribo."));
        permissions.require(member, com.tribalbattle.tribal_battle_api.game.rules.TribePermission.RECRUIT);
        return new Leader(me, tribe);
    }

    private RecruitingResponse recruitingFor(GamePlayer me) {
        UUID worldId = me.getWorldId();
        Scores scores = scores(worldId);
        Map<UUID, List<GameTribeMember>> membersByTribe = memberRepository.findAllByPlayerIdIn(scores.points().keySet()).stream()
                .collect(Collectors.groupingBy(GameTribeMember::getTribeId));
        List<GameTribe> all = tribeRepository.findAllByWorldId(worldId);
        Map<UUID, Long> tribePoints = new HashMap<>();
        all.forEach(t -> tribePoints.put(t.getId(), membersByTribe.getOrDefault(t.getId(), List.of()).stream()
                .mapToLong(m -> scores.points().getOrDefault(m.getPlayerId(), 0L)).sum()));
        List<UUID> byPoints = all.stream().map(GameTribe::getId)
                .sorted(Comparator.comparingLong((UUID id) -> tribePoints.get(id)).reversed()).toList();
        Map<UUID, UUID> myPending = applicationRepository.findAllByPlayerIdAndStatus(me.getId(), Status.PENDING).stream()
                .collect(Collectors.toMap(GameTribeApplication::getTribeId, GameTribeApplication::getId, (a, b) -> a));

        List<RecruitingTribe> tribes = all.stream()
                .filter(GameTribe::isRecruiting)
                .sorted(Comparator.comparingLong((GameTribe t) -> tribePoints.get(t.getId())).reversed())
                .map(t -> new RecruitingTribe(
                        t.getId(), t.getName(), t.getTag(), t.getRecruitText(),
                        memberRepository.countByTribeId(t.getId()), TribeService.MAX_MEMBERS,
                        tribePoints.get(t.getId()), byPoints.indexOf(t.getId()) + 1,
                        myPending.get(t.getId()), TribeService.tribeCrest(t)))
                .toList();

        List<GameTribeApplication> mine = applicationRepository.findAllByPlayerIdOrderByCreatedAtDesc(me.getId(), PageRequest.of(0, HISTORY));
        Map<UUID, GameTribe> tribeById = tribeRepository.findAllById(mine.stream().map(GameTribeApplication::getTribeId).toList())
                .stream().collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        List<MyApplication> applications = mine.stream()
                .filter(a -> tribeById.containsKey(a.getTribeId()))
                .map(a -> {
                    GameTribe t = tribeById.get(a.getTribeId());
                    return new MyApplication(a.getId(), new TribeRef(t.getId(), t.getName(), t.getTag()), a.getMessage(),
                            a.getStatus().name(), a.getAnswer(), a.getDecidedBy(), a.getCreatedAt(), a.getDecidedAt());
                })
                .toList();
        return new RecruitingResponse(memberRepository.existsById(me.getId()), MAX_PENDING, tribes, applications);
    }

    private TribeApplicationsResponse pendingOf(GameTribe tribe) {
        List<GameTribeApplication> pending = applicationRepository.findAllByTribeIdAndStatusOrderByCreatedAtAsc(tribe.getId(), Status.PENDING);
        Map<UUID, GamePlayer> players = playerRepository.findAllById(pending.stream().map(GameTribeApplication::getPlayerId).toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        Scores scores = scores(tribe.getWorldId());
        return new TribeApplicationsResponse(tribe.isRecruiting(), tribe.getRecruitText(), pending.stream()
                .filter(a -> players.containsKey(a.getPlayerId()))
                .map(a -> new ApplicationResponse(
                        a.getId(),
                        a.getPlayerId(),
                        players.get(a.getPlayerId()).getName(),
                        scores.points().getOrDefault(a.getPlayerId(), 0L),
                        scores.villages().getOrDefault(a.getPlayerId(), 0L),
                        scores.rank().getOrDefault(a.getPlayerId(), 0),
                        a.getMessage(),
                        a.getCreatedAt()))
                .toList());
    }

    private record Scores(Map<UUID, Long> points, Map<UUID, Long> villages, Map<UUID, Integer> rank) {
    }

    private Scores scores(UUID worldId) {
        Map<UUID, Long> points = new HashMap<>();
        Map<UUID, Long> villages = new HashMap<>();
        Map<UUID, Integer> rank = new HashMap<>();
        int position = 0;
        for (PlayerScore score : villageRepository.playerScores(worldId)) {
            position++;
            points.put(score.getPlayerId(), score.getPoints());
            villages.put(score.getPlayerId(), score.getVillages());
            rank.put(score.getPlayerId(), position);
        }
        return new Scores(points, villages, rank);
    }

    private void close(GameTribeApplication application, Status status, String answer, String decidedBy) {
        application.setStatus(status);
        application.setAnswer(answer);
        application.setDecidedBy(decidedBy);
        application.setDecidedAt(access.now());
        applicationRepository.save(application);
    }

    private static void requirePending(GameTribeApplication application) {
        if (application.getStatus() != Status.PENDING) {
            throw GameException.conflict("APPLICATION_DECIDED", "Esta candidatura já foi respondida.");
        }
    }

    private GameTribeApplication requireApplication(UUID id) {
        return applicationRepository.findById(id).orElseThrow(TribeApplicationService::notFound);
    }

    private static GameException notFound() {
        return GameException.notFound("APPLICATION_NOT_FOUND", "Candidatura não encontrada.");
    }

    private GamePlayer me(String authorizationHeader, UUID worldId) {
        return access.requirePlayer(access.requireUser(authorizationHeader), worldId);
    }
}
