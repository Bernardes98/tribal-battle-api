package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.DiplomacyDtos.DiplomacyResponse;
import com.tribalbattle.tribal_battle_api.game.dto.DiplomacyDtos.Proposal;
import com.tribalbattle.tribal_battle_api.game.dto.DiplomacyDtos.RelationRow;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeRef;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeProposal;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeRelation;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeProposalRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRelationRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.rules.TribePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The diplomacy screen of a tribe: how it sees the other tribes, how they see it, and the
 * alliance and non-aggression pacts offered in both directions.
 *
 * <p>A tribe can still mark anyone on its own (see {@link TribeService#setRelation}). A pact is the
 * two-sided version: one tribe offers it, the other accepts, and both end up marked the same way.
 */
@Service
@RequiredArgsConstructor
public class DiplomacyService {

    private final GameAccess access;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRelationRepository relationRepository;
    private final GameTribeProposalRepository proposalRepository;
    private final TribePermissions permissions;
    private final TribeHistory history;
    private final TribeChatLog tribeChat;

    @Transactional(readOnly = true)
    public DiplomacyResponse diplomacy(String authorizationHeader, UUID tribeId) {
        Member member = member(authorizationHeader, tribeId);
        return view(member.tribe(), permissions.has(member.member(), TribePermission.DIPLOMACY));
    }

    @Transactional
    public DiplomacyResponse propose(String authorizationHeader, UUID tribeId, UUID otherTribeId, String type) {
        Member member = diplomat(authorizationHeader, tribeId);
        GameTribe other = tribeRepository.findById(otherTribeId)
                .filter(t -> t.getWorldId().equals(member.tribe().getWorldId()) && !t.getId().equals(tribeId))
                .orElseThrow(() -> GameException.badRequest("TRIBE_INVALID_RELATION", "Relação inválida."));
        GameTribeRelation.Type pact = pactType(type);
        if (typeOf(tribeId, otherTribeId) == pact && typeOf(otherTribeId, tribeId) == pact) {
            throw GameException.conflict("PACT_EXISTS", "As duas tribos já têm esse acordo.");
        }
        // They already offered us the same: offering it back is the same as accepting.
        GameTribeProposal theirs = proposalRepository.findByTribeIdAndOtherTribeId(otherTribeId, tribeId).orElse(null);
        if (theirs != null && theirs.getType() == pact) {
            seal(theirs, member);
            return view(member.tribe(), true);
        }
        GameTribeProposal proposal = proposalRepository.findByTribeIdAndOtherTribeId(tribeId, otherTribeId)
                .orElseGet(() -> GameTribeProposal.builder().tribeId(tribeId).otherTribeId(otherTribeId).build());
        proposal.setType(pact);
        proposal.setProposedBy(member.player().getName());
        proposal.setCreatedAt(access.now());
        proposalRepository.save(proposal);
        String label = label(pact);
        history.record(tribeId, TribeHistory.Kind.RELATION,
                member.player().getName() + " propôs " + label + " a [" + other.getTag() + "].", member.player().getId());
        history.record(otherTribeId, TribeHistory.Kind.RELATION,
                "[" + member.tribe().getTag() + "] propôs " + label + " à tribo.", null);
        tribeChat.system(otherTribeId, "[" + member.tribe().getTag() + "] propôs " + label + ". Veja em Tribo → Diplomacia.");
        return view(member.tribe(), true);
    }

    @Transactional
    public DiplomacyResponse accept(String authorizationHeader, UUID proposalId) {
        GameTribeProposal proposal = requireProposal(proposalId);
        Member member = diplomat(authorizationHeader, proposal.getOtherTribeId());
        seal(proposal, member);
        return view(member.tribe(), true);
    }

    /** The receiving tribe declines it, or the tribe that offered it takes it back. */
    @Transactional
    public DiplomacyResponse decline(String authorizationHeader, UUID proposalId, UUID tribeId) {
        GameTribeProposal proposal = requireProposal(proposalId);
        if (!tribeId.equals(proposal.getTribeId()) && !tribeId.equals(proposal.getOtherTribeId())) {
            throw notFound();
        }
        Member member = diplomat(authorizationHeader, tribeId);
        boolean withdrawn = tribeId.equals(proposal.getTribeId());
        UUID otherId = withdrawn ? proposal.getOtherTribeId() : proposal.getTribeId();
        String otherTag = tribeRepository.findById(otherId).map(GameTribe::getTag).orElse("?");
        String label = label(proposal.getType());
        proposalRepository.delete(proposal);
        if (withdrawn) {
            history.record(tribeId, TribeHistory.Kind.RELATION,
                    member.player().getName() + " retirou a proposta de " + label + " a [" + otherTag + "].", member.player().getId());
            history.record(otherId, TribeHistory.Kind.RELATION,
                    "[" + member.tribe().getTag() + "] retirou a proposta de " + label + ".", null);
        } else {
            history.record(tribeId, TribeHistory.Kind.RELATION,
                    member.player().getName() + " recusou a proposta de " + label + " de [" + otherTag + "].", member.player().getId());
            history.record(otherId, TribeHistory.Kind.RELATION,
                    "[" + member.tribe().getTag() + "] recusou a proposta de " + label + ".", null);
        }
        return view(member.tribe(), true);
    }


    // --------------------------------------------------------------- helpers

    private void seal(GameTribeProposal proposal, Member accepter) {
        UUID a = proposal.getTribeId();
        UUID b = proposal.getOtherTribeId();
        mark(a, b, proposal.getType());
        mark(b, a, proposal.getType());
        proposalRepository.delete(proposal);
        // A pending offer the other way (of another type) is answered by this one.
        proposalRepository.findByTribeIdAndOtherTribeId(b, a).ifPresent(proposalRepository::delete);
        relationRepository.flush();
        String tagA = tribeRepository.findById(a).map(GameTribe::getTag).orElse("?");
        String tagB = tribeRepository.findById(b).map(GameTribe::getTag).orElse("?");
        String label = label(proposal.getType());
        UUID by = accepter.tribe().getId().equals(b) ? accepter.player().getId() : null;
        history.record(a, TribeHistory.Kind.RELATION, "[" + tagB + "] aceitou " + label + ". Agora é um acordo das duas tribos.",
                accepter.tribe().getId().equals(a) ? accepter.player().getId() : null);
        history.record(b, TribeHistory.Kind.RELATION, accepter.player().getName() + " aceitou " + label + " com [" + tagA + "].", by);
        tribeChat.system(a, "Acordo fechado: " + label + " com [" + tagB + "].");
        tribeChat.system(b, "Acordo fechado: " + label + " com [" + tagA + "].");
    }

    private void mark(UUID tribeId, UUID otherTribeId, GameTribeRelation.Type type) {
        GameTribeRelation relation = relationRepository.findByTribeIdAndOtherTribeId(tribeId, otherTribeId)
                .orElseGet(() -> GameTribeRelation.builder().tribeId(tribeId).otherTribeId(otherTribeId).build());
        relation.setType(type);
        relationRepository.save(relation);
    }

    private GameTribeRelation.Type typeOf(UUID tribeId, UUID otherTribeId) {
        return relationRepository.findByTribeIdAndOtherTribeId(tribeId, otherTribeId).map(GameTribeRelation::getType).orElse(null);
    }

    private DiplomacyResponse view(GameTribe tribe, boolean canEdit) {
        UUID id = tribe.getId();
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(tribe.getWorldId()).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        Map<UUID, GameTribeRelation.Type> ours = relationRepository.findAllByTribeId(id).stream()
                .collect(Collectors.toMap(GameTribeRelation::getOtherTribeId, GameTribeRelation::getType));
        Map<UUID, GameTribeRelation.Type> theirs = relationRepository.findAllByOtherTribeId(id).stream()
                .collect(Collectors.toMap(GameTribeRelation::getTribeId, GameTribeRelation::getType));
        Set<UUID> others = new LinkedHashSet<>(ours.keySet());
        others.addAll(theirs.keySet());
        List<RelationRow> rows = others.stream()
                .filter(tribes::containsKey)
                .map(other -> {
                    GameTribeRelation.Type o = ours.get(other);
                    GameTribeRelation.Type t = theirs.get(other);
                    return new RelationRow(ref(tribes.get(other)), o == null ? null : o.name(), t == null ? null : t.name(), o != null && o == t);
                })
                .sorted(Comparator.comparingInt(DiplomacyService::order).thenComparing(r -> r.tribe().tag()))
                .toList();
        List<Proposal> received = proposalRepository.findAllByOtherTribeId(id).stream()
                .filter(p -> tribes.containsKey(p.getTribeId()))
                .sorted(Comparator.comparing(GameTribeProposal::getCreatedAt).reversed())
                .map(p -> new Proposal(p.getId(), ref(tribes.get(p.getTribeId())), p.getType().name(), p.getProposedBy(), p.getCreatedAt()))
                .toList();
        List<Proposal> sent = proposalRepository.findAllByTribeId(id).stream()
                .filter(p -> tribes.containsKey(p.getOtherTribeId()))
                .sorted(Comparator.comparing(GameTribeProposal::getCreatedAt).reversed())
                .map(p -> new Proposal(p.getId(), ref(tribes.get(p.getOtherTribeId())), p.getType().name(), p.getProposedBy(), p.getCreatedAt()))
                .toList();
        return new DiplomacyResponse(canEdit, rows, received, sent);
    }

    /** Mutual pacts first, then one-sided marks, enemies last. */
    private static int order(RelationRow row) {
        String type = row.ours() != null ? row.ours() : row.theirs();
        int base = switch (type) {
            case "ALLY" -> 0;
            case "NAP" -> 1;
            default -> 2;
        };
        return base * 2 + (row.mutual() ? 0 : 1);
    }

    private static TribeRef ref(GameTribe tribe) {
        return new TribeRef(tribe.getId(), tribe.getName(), tribe.getTag());
    }

    private static GameTribeRelation.Type pactType(String type) {
        if ("ALLY".equalsIgnoreCase(type)) {
            return GameTribeRelation.Type.ALLY;
        }
        if ("NAP".equalsIgnoreCase(type)) {
            return GameTribeRelation.Type.NAP;
        }
        throw GameException.badRequest("PACT_TYPE", "Só é possível propor aliança ou pacto de não agressão.");
    }

    static String label(GameTribeRelation.Type type) {
        return switch (type) {
            case ALLY -> "aliança";
            case NAP -> "pacto de não agressão";
            case ENEMY -> "inimizade";
        };
    }

    private GameTribeProposal requireProposal(UUID id) {
        return proposalRepository.findById(id).orElseThrow(DiplomacyService::notFound);
    }

    private static GameException notFound() {
        return GameException.notFound("PROPOSAL_NOT_FOUND", "Proposta não encontrada.");
    }

    private record Member(GamePlayer player, GameTribe tribe, GameTribeMember member) {
    }

    private Member member(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = tribeRepository.findById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), tribe.getWorldId());
        GameTribeMember member = memberRepository.findById(me.getId())
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER", "Você não é membro desta tribo."));
        return new Member(me, tribe, member);
    }

    private Member diplomat(String authorizationHeader, UUID tribeId) {
        Member member = member(authorizationHeader, tribeId);
        permissions.require(member.member(), TribePermission.DIPLOMACY);
        return member;
    }
}
