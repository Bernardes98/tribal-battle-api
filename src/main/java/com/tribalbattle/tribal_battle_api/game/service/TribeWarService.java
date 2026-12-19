package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.WarDtos.WarPlayer;
import com.tribalbattle.tribal_battle_api.game.dto.WarDtos.WarResponse;
import com.tribalbattle.tribal_battle_api.game.dto.WarDtos.WarSide;
import com.tribalbattle.tribal_battle_api.game.dto.WarDtos.WarsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeRelation;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeWar;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeWarPlayer;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeProposalRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRelationRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeWarPlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeWarRepository;
import com.tribalbattle.tribal_battle_api.game.rules.TribePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.NumberFormat;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Wars between tribes: declaring one, the score page, and making peace. A war is one record per
 * pair of tribes while it lasts; both tribes are marked as enemies of each other while it runs.
 */
@Service
@RequiredArgsConstructor
public class TribeWarService {

    /** Wars of the world list: every active one plus the most recent ended ones. */
    private static final int ENDED_SHOWN = 20;
    /** Players shown per side. */
    private static final int TOP = 5;

    private final GameAccess access;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRelationRepository relationRepository;
    private final GameTribeProposalRepository proposalRepository;
    private final GameTribeWarRepository warRepository;
    private final GameTribeWarPlayerRepository warPlayerRepository;
    private final TribePermissions permissions;
    private final TribeHistory history;
    private final TribeChatLog tribeChat;

    // ----------------------------------------------------------------- read

    /** Every active war of the world, then the most recent ended ones. Open to every player of the world. */
    @Transactional(readOnly = true)
    public WarsResponse world(String authorizationHeader, UUID worldId) {
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        List<GameTribeWar> all = warRepository.findAllByWorldIdOrderByStartedAtDesc(worldId);
        List<GameTribeWar> shown = new java.util.ArrayList<>(all.stream().filter(GameTribeWar::isActive).toList());
        all.stream().filter(w -> !w.isActive())
                .sorted(Comparator.comparing(GameTribeWar::getEndedAt).reversed())
                .limit(ENDED_SHOWN)
                .forEach(shown::add);
        return views(shown, me);
    }

    @Transactional(readOnly = true)
    public WarsResponse ofTribe(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = requireTribe(tribeId);
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), tribe.getWorldId());
        return views(warRepository.findAllOf(tribeId), me);
    }

    @Transactional(readOnly = true)
    public WarResponse war(String authorizationHeader, UUID warId) {
        GameTribeWar war = requireWar(warId);
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), war.getWorldId());
        return views(List.of(war), me).wars().get(0);
    }

    // ---------------------------------------------------------------- write

    @Transactional
    public WarResponse declare(String authorizationHeader, UUID tribeId, UUID otherTribeId, String reason) {
        Member member = diplomat(authorizationHeader, tribeId);
        GameTribe other = tribeRepository.findById(otherTribeId)
                .filter(t -> t.getWorldId().equals(member.tribe().getWorldId()) && !t.getId().equals(tribeId))
                .orElseThrow(() -> GameException.badRequest("WAR_INVALID", "Escolha outra tribo deste mundo."));
        if (!warRepository.findActiveBetween(tribeId, otherTribeId).isEmpty()) {
            throw GameException.conflict("WAR_EXISTS", "As duas tribos já estão em guerra.");
        }
        String clean = reason == null ? "" : reason.strip();
        GameTribeWar war = warRepository.save(GameTribeWar.builder()
                .worldId(member.tribe().getWorldId())
                .tribeA(tribeId)
                .tribeB(otherTribeId)
                .tagA(member.tribe().getTag())
                .tagB(other.getTag())
                .nameA(member.tribe().getName())
                .nameB(other.getName())
                .declaredBy(member.player().getName())
                .reason(clean.isEmpty() ? null : clean)
                .startedAt(access.now())
                .build());
        // While the war lasts the two tribes are enemies, and pacts between them are off.
        mark(tribeId, otherTribeId, GameTribeRelation.Type.ENEMY);
        mark(otherTribeId, tribeId, GameTribeRelation.Type.ENEMY);
        proposalRepository.findByTribeIdAndOtherTribeId(tribeId, otherTribeId).ifPresent(proposalRepository::delete);
        proposalRepository.findByTribeIdAndOtherTribeId(otherTribeId, tribeId).ifPresent(proposalRepository::delete);
        String because = clean.isEmpty() ? "" : " Motivo: " + clean;
        history.record(tribeId, TribeHistory.Kind.WAR,
                member.player().getName() + " declarou guerra a [" + other.getTag() + "]." + because, member.player().getId());
        history.record(otherTribeId, TribeHistory.Kind.WAR, "[" + member.tribe().getTag() + "] declarou guerra à tribo." + because, null);
        tribeChat.system(tribeId, "Guerra declarada contra [" + other.getTag() + "].");
        tribeChat.system(otherTribeId, "[" + member.tribe().getTag() + "] declarou guerra à tribo!");
        return views(List.of(war), member.player()).wars().get(0);
    }

    /**
     * Offers peace for {@code tribeId}'s side, or accepts the peace the other side offered.
     */
    @Transactional
    public WarResponse peace(String authorizationHeader, UUID warId, UUID tribeId) {
        GameTribeWar war = requireActive(warId, tribeId);
        Member member = diplomat(authorizationHeader, tribeId);
        UUID otherId = war.getTribeA().equals(tribeId) ? war.getTribeB() : war.getTribeA();
        String myTag = member.tribe().getTag();
        String otherTag = war.getTribeA().equals(tribeId) ? war.getTagB() : war.getTagA();
        if (tribeId.equals(war.getPeaceOfferTribe())) {
            throw GameException.conflict("PEACE_PENDING", "A sua tribo já ofereceu paz. Aguarde a resposta.");
        }
        if (war.getPeaceOfferTribe() == null) {
            war.setPeaceOfferTribe(tribeId);
            warRepository.save(war);
            history.record(tribeId, TribeHistory.Kind.WAR,
                    member.player().getName() + " ofereceu paz a [" + otherTag + "].", member.player().getId());
            history.record(otherId, TribeHistory.Kind.WAR, "[" + myTag + "] ofereceu paz.", null);
            tribeChat.system(otherId, "[" + myTag + "] ofereceu paz. Veja em Tribo → Guerras.");
            return views(List.of(war), member.player()).wars().get(0);
        }
        end(war, GameTribeWar.EndReason.PEACE);
        unmark(war.getTribeA(), war.getTribeB());
        unmark(war.getTribeB(), war.getTribeA());
        String summary = " " + summary(war);
        history.record(tribeId, TribeHistory.Kind.WAR,
                member.player().getName() + " aceitou a paz com [" + otherTag + "]. Fim da guerra." + summary, member.player().getId());
        history.record(otherId, TribeHistory.Kind.WAR, "[" + myTag + "] aceitou a paz. Fim da guerra." + summary, null);
        tribeChat.system(tribeId, "Paz com [" + otherTag + "]. A guerra acabou.");
        tribeChat.system(otherId, "Paz com [" + myTag + "]. A guerra acabou.");
        return views(List.of(war), member.player()).wars().get(0);
    }

    /** Takes back the peace your side offered, or turns down the one the other side offered. */
    @Transactional
    public WarResponse refusePeace(String authorizationHeader, UUID warId, UUID tribeId) {
        GameTribeWar war = requireActive(warId, tribeId);
        Member member = diplomat(authorizationHeader, tribeId);
        if (war.getPeaceOfferTribe() == null) {
            throw GameException.conflict("PEACE_NONE", "Não há oferta de paz.");
        }
        boolean mine = tribeId.equals(war.getPeaceOfferTribe());
        UUID otherId = war.getTribeA().equals(tribeId) ? war.getTribeB() : war.getTribeA();
        String otherTag = war.getTribeA().equals(tribeId) ? war.getTagB() : war.getTagA();
        war.setPeaceOfferTribe(null);
        warRepository.save(war);
        history.record(tribeId, TribeHistory.Kind.WAR, member.player().getName()
                + (mine ? " retirou a oferta de paz a [" : " recusou a paz de [") + otherTag + "].", member.player().getId());
        history.record(otherId, TribeHistory.Kind.WAR, "[" + member.tribe().getTag() + "]"
                + (mine ? " retirou a oferta de paz." : " recusou a paz."), null);
        return views(List.of(war), member.player()).wars().get(0);
    }

    /** Ends the wars of a tribe that is about to dissolve. */
    public void dissolved(UUID tribeId) {
        for (GameTribeWar war : warRepository.findActiveOf(tribeId)) {
            end(war, GameTribeWar.EndReason.DISSOLVED);
            UUID otherId = war.getTribeA().equals(tribeId) ? war.getTribeB() : war.getTribeA();
            String tag = war.getTribeA().equals(tribeId) ? war.getTagA() : war.getTagB();
            history.record(otherId, TribeHistory.Kind.WAR, "[" + tag + "] foi dissolvida. Fim da guerra. " + summary(war), null);
        }
    }

    // --------------------------------------------------------------- helpers

    private void end(GameTribeWar war, GameTribeWar.EndReason reason) {
        war.setEndedAt(access.now());
        war.setEndReason(reason);
        war.setPeaceOfferTribe(null);
        warRepository.save(war);
    }

    private String summary(GameTribeWar war) {
        NumberFormat number = NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR"));
        return "Placar: [" + war.getTagA() + "] " + war.getConquestsA() + " aldeias e " + number.format(war.getKillsA())
                + " tropas derrotadas; [" + war.getTagB() + "] " + war.getConquestsB() + " aldeias e "
                + number.format(war.getKillsB()) + " tropas derrotadas.";
    }

    private void mark(UUID tribeId, UUID otherTribeId, GameTribeRelation.Type type) {
        GameTribeRelation relation = relationRepository.findByTribeIdAndOtherTribeId(tribeId, otherTribeId)
                .orElseGet(() -> GameTribeRelation.builder().tribeId(tribeId).otherTribeId(otherTribeId).build());
        relation.setType(type);
        relationRepository.save(relation);
    }

    /** After peace the enemy marks go away; other marks a tribe set on its own stay. */
    private void unmark(UUID tribeId, UUID otherTribeId) {
        relationRepository.findByTribeIdAndOtherTribeId(tribeId, otherTribeId)
                .filter(r -> r.getType() == GameTribeRelation.Type.ENEMY)
                .ifPresent(relationRepository::delete);
    }

    private WarsResponse views(List<GameTribeWar> wars, GamePlayer viewer) {
        if (wars.isEmpty()) {
            return new WarsResponse(List.of());
        }
        UUID worldId = wars.get(0).getWorldId();
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        GameTribeMember membership = memberRepository.findById(viewer.getId()).orElse(null);
        UUID myTribe = membership == null ? null : membership.getTribeId();
        boolean diplomat = membership != null && permissions.has(membership, TribePermission.DIPLOMACY);
        return new WarsResponse(wars.stream().map(war -> {
            List<GameTribeWarPlayer> players = warPlayerRepository.findAllByWarId(war.getId());
            String mySide = war.getTribeA().equals(myTribe) ? "A" : war.getTribeB().equals(myTribe) ? "B" : null;
            String offeredBy = war.getPeaceOfferTribe() == null ? null : war.getPeaceOfferTribe().equals(war.getTribeA()) ? "A" : "B";
            return new WarResponse(
                    war.getId(),
                    side(war.getTribeA(), war.getTagA(), war.getNameA(), tribes, war.getAttacksA(), war.getKillsA(), war.getLootA(), war.getConquestsA(), players, "A"),
                    side(war.getTribeB(), war.getTagB(), war.getNameB(), tribes, war.getAttacksB(), war.getKillsB(), war.getLootB(), war.getConquestsB(), players, "B"),
                    war.getDeclaredBy(),
                    war.getReason(),
                    war.getStartedAt(),
                    war.getEndedAt(),
                    war.getEndReason() == null ? null : war.getEndReason().name(),
                    war.isActive(),
                    offeredBy,
                    mySide,
                    war.isActive() && mySide != null && diplomat
            );
        }).toList());
    }

    private static WarSide side(UUID tribeId, String tag, String name, Map<UUID, GameTribe> tribes,
                                int attacks, long kills, long loot, int conquests, List<GameTribeWarPlayer> players, String side) {
        GameTribe tribe = tribes.get(tribeId);
        List<WarPlayer> top = players.stream()
                .filter(p -> p.getSide().equals(side))
                .sorted(Comparator.comparingInt(GameTribeWarPlayer::getConquests).reversed()
                        .thenComparing(Comparator.comparingLong(GameTribeWarPlayer::getKills).reversed())
                        .thenComparing(Comparator.comparingLong(GameTribeWarPlayer::getLoot).reversed()))
                .limit(TOP)
                .map(p -> new WarPlayer(p.getPlayerId(), p.getPlayerName(), p.getKills(), p.getLoot(), p.getConquests()))
                .toList();
        return new WarSide(tribeId, tribe == null ? tag : tribe.getTag(), tribe == null ? name : tribe.getName(),
                tribe == null ? null : TribeService.tribeCrest(tribe), tribe != null, attacks, kills, loot, conquests, top);
    }

    private GameTribeWar requireWar(UUID id) {
        return warRepository.findById(id).orElseThrow(() -> GameException.notFound("WAR_NOT_FOUND", "Guerra não encontrada."));
    }

    private GameTribeWar requireActive(UUID id, UUID tribeId) {
        GameTribeWar war = requireWar(id);
        if (!war.involves(tribeId)) {
            throw GameException.notFound("WAR_NOT_FOUND", "Guerra não encontrada.");
        }
        if (!war.isActive()) {
            throw GameException.conflict("WAR_ENDED", "Esta guerra já acabou.");
        }
        return war;
    }

    private GameTribe requireTribe(UUID tribeId) {
        return tribeRepository.findById(tribeId).orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
    }

    private record Member(GamePlayer player, GameTribe tribe) {
    }

    private Member diplomat(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = requireTribe(tribeId);
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), tribe.getWorldId());
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER", "Você não é membro desta tribo."));
        permissions.require(member, TribePermission.DIPLOMACY);
        return new Member(me, tribe);
    }
}
