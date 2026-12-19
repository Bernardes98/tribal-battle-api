package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.PollDtos.Poll;
import com.tribalbattle.tribal_battle_api.game.dto.PollDtos.PollOption;
import com.tribalbattle.tribal_battle_api.game.dto.PollDtos.PollsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribePoll;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribePollOption;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribePollVote;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribePollOptionRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribePollRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribePollVoteRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.rules.TribePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Polls inside a tribe: someone with the polls permission asks, every member votes, everyone sees the result.
 */
@Service
@RequiredArgsConstructor
public class TribePollService {

    /** How long a poll may stay open by itself; null means until someone closes it. */
    public static final Set<Integer> DURATIONS = Set.of(24, 72, 168);
    public static final int MAX_OPEN = 10;
    private static final int CLOSED_SHOWN = 20;
    private static final int MAX_OPTION = 100;

    private final GameAccess access;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribePollRepository pollRepository;
    private final GameTribePollOptionRepository optionRepository;
    private final GameTribePollVoteRepository voteRepository;
    private final TribePermissions permissions;
    private final TribeChatLog tribeChat;
    private final WordFilter wordFilter;

    @Transactional(readOnly = true)
    public PollsResponse polls(String authorizationHeader, UUID tribeId) {
        return view(member(authorizationHeader, tribeId));
    }

    @Transactional
    public PollsResponse create(String authorizationHeader, UUID tribeId, String question, List<String> options,
                                boolean multiple, boolean secret, Integer hours) {
        Member member = member(authorizationHeader, tribeId);
        permissions.require(member.member(), TribePermission.POLLS);
        Instant now = access.now();
        String q = question == null ? "" : question.strip();
        if (q.length() < 3 || q.length() > 200) {
            throw GameException.badRequest("POLL_QUESTION", "A pergunta precisa ter de 3 a 200 letras.");
        }
        List<String> clean = new ArrayList<>(new LinkedHashSet<>((options == null ? List.<String>of() : options).stream()
                .map(o -> o == null ? "" : o.strip())
                .filter(o -> !o.isEmpty())
                .toList()));
        if (clean.size() < 2 || clean.size() > 6) {
            throw GameException.badRequest("POLL_OPTIONS", "Uma enquete tem de 2 a 6 opções diferentes.");
        }
        if (clean.stream().anyMatch(o -> o.length() > MAX_OPTION)) {
            throw GameException.badRequest("POLL_OPTIONS", "Cada opção pode ter até 100 letras.");
        }
        if (hours != null && !DURATIONS.contains(hours)) {
            throw GameException.badRequest("POLL_DURATION", "Escolha 1, 3 ou 7 dias, ou sem prazo.");
        }
        long open = pollRepository.findAllByTribeIdOrderByCreatedAtDesc(tribeId).stream().filter(p -> p.isOpen(now)).count();
        if (open >= MAX_OPEN) {
            throw GameException.conflict("POLL_LIMIT", "A tribo já tem " + MAX_OPEN + " enquetes abertas. Encerre alguma antes.");
        }
        GameTribePoll poll = pollRepository.save(GameTribePoll.builder()
                .tribeId(tribeId)
                .question(wordFilter.clean(q))
                .createdById(member.player().getId())
                .createdByName(member.player().getName())
                .createdAt(now)
                .closesAt(hours == null ? null : now.plus(Duration.ofHours(hours)))
                .multiple(multiple)
                .secret(secret)
                .build());
        for (int i = 0; i < clean.size(); i++) {
            optionRepository.save(GameTribePollOption.builder().pollId(poll.getId()).position(i).text(wordFilter.clean(clean.get(i))).build());
        }
        tribeChat.system(tribeId, member.player().getName() + " abriu uma enquete: " + poll.getQuestion());
        return view(member);
    }

    /** Replaces the viewer's choice. An empty list takes the vote back. */
    @Transactional
    public PollsResponse vote(String authorizationHeader, UUID pollId, List<UUID> optionIds) {
        GameTribePoll poll = requirePoll(pollId);
        Member member = member(authorizationHeader, poll.getTribeId());
        Instant now = access.now();
        if (!poll.isOpen(now)) {
            throw GameException.conflict("POLL_CLOSED", "Esta enquete já foi encerrada.");
        }
        Set<UUID> valid = optionRepository.findAllByPollIdInOrderByPosition(List.of(pollId)).stream()
                .map(GameTribePollOption::getId).collect(Collectors.toSet());
        Set<UUID> chosen = new LinkedHashSet<>(optionIds == null ? List.of() : optionIds);
        if (!valid.containsAll(chosen)) {
            throw GameException.badRequest("POLL_OPTION", "Opção inválida.");
        }
        if (!poll.isMultiple() && chosen.size() > 1) {
            throw GameException.badRequest("POLL_SINGLE", "Nesta enquete só vale uma opção.");
        }
        voteRepository.deleteAll(voteRepository.findAllByPollIdAndPlayerId(pollId, member.player().getId()));
        voteRepository.flush();
        for (UUID option : chosen) {
            voteRepository.save(GameTribePollVote.builder()
                    .pollId(pollId)
                    .playerId(member.player().getId())
                    .optionId(option)
                    .playerName(member.player().getName())
                    .votedAt(now)
                    .build());
        }
        return view(member);
    }

    @Transactional
    public PollsResponse close(String authorizationHeader, UUID pollId) {
        GameTribePoll poll = requirePoll(pollId);
        Member member = member(authorizationHeader, poll.getTribeId());
        requireCanClose(member, poll);
        Instant now = access.now();
        if (!poll.isOpen(now)) {
            throw GameException.conflict("POLL_CLOSED", "Esta enquete já foi encerrada.");
        }
        poll.setClosedAt(now);
        pollRepository.save(poll);
        tribeChat.system(poll.getTribeId(), member.player().getName() + " encerrou a enquete: " + poll.getQuestion());
        return view(member);
    }

    @Transactional
    public PollsResponse delete(String authorizationHeader, UUID pollId) {
        GameTribePoll poll = requirePoll(pollId);
        Member member = member(authorizationHeader, poll.getTribeId());
        requireCanClose(member, poll);
        voteRepository.deleteAllByPollId(pollId);
        optionRepository.deleteAllByPollId(pollId);
        pollRepository.delete(poll);
        return view(member);
    }

    /** Removes every poll of a tribe that is about to disappear. */
    public void forget(UUID tribeId) {
        for (GameTribePoll poll : pollRepository.findAllByTribeIdOrderByCreatedAtDesc(tribeId)) {
            voteRepository.deleteAllByPollId(poll.getId());
            optionRepository.deleteAllByPollId(poll.getId());
        }
        pollRepository.deleteAllByTribeId(tribeId);
    }

    // --------------------------------------------------------------- helpers

    private void requireCanClose(Member member, GameTribePoll poll) {
        if (!poll.getCreatedById().equals(member.player().getId())) {
            permissions.require(member.member(), TribePermission.POLLS);
        }
    }

    private PollsResponse view(Member member) {
        Instant now = access.now();
        UUID me = member.player().getId();
        boolean manager = permissions.has(member.member(), TribePermission.POLLS);
        List<GameTribePoll> all = pollRepository.findAllByTribeIdOrderByCreatedAtDesc(member.tribe().getId());
        List<GameTribePoll> shown = new ArrayList<>(all.stream().filter(p -> p.isOpen(now)).toList());
        all.stream().filter(p -> !p.isOpen(now)).limit(CLOSED_SHOWN).forEach(shown::add);
        List<UUID> ids = shown.stream().map(GameTribePoll::getId).toList();
        Map<UUID, List<GameTribePollOption>> options = ids.isEmpty() ? Map.of()
                : optionRepository.findAllByPollIdInOrderByPosition(ids).stream().collect(Collectors.groupingBy(GameTribePollOption::getPollId));
        Map<UUID, List<GameTribePollVote>> votes = ids.isEmpty() ? Map.of()
                : voteRepository.findAllByPollIdIn(ids).stream().collect(Collectors.groupingBy(GameTribePollVote::getPollId));
        int waiting = 0;
        List<Poll> polls = new ArrayList<>();
        for (GameTribePoll poll : shown) {
            List<GameTribePollVote> pollVotes = votes.getOrDefault(poll.getId(), List.of());
            boolean open = poll.isOpen(now);
            boolean voted = pollVotes.stream().anyMatch(v -> v.getPlayerId().equals(me));
            if (open && !voted) {
                waiting++;
            }
            List<PollOption> rows = options.getOrDefault(poll.getId(), List.of()).stream().map(option -> {
                List<GameTribePollVote> forOption = pollVotes.stream().filter(v -> v.getOptionId().equals(option.getId())).toList();
                return new PollOption(option.getId(), option.getText(), forOption.size(),
                        forOption.stream().anyMatch(v -> v.getPlayerId().equals(me)),
                        poll.isSecret() ? List.of() : forOption.stream().map(GameTribePollVote::getPlayerName).sorted().toList());
            }).toList();
            int voters = (int) pollVotes.stream().map(GameTribePollVote::getPlayerId).distinct().count();
            polls.add(new Poll(poll.getId(), poll.getQuestion(), poll.getCreatedByName(), poll.getCreatedAt(), poll.getClosesAt(),
                    poll.endedAt(now), open, poll.isMultiple(), poll.isSecret(), voters, rows,
                    manager || poll.getCreatedById().equals(me)));
        }
        return new PollsResponse(manager, waiting, polls);
    }

    private GameTribePoll requirePoll(UUID id) {
        return pollRepository.findById(id).orElseThrow(() -> GameException.notFound("POLL_NOT_FOUND", "Enquete não encontrada."));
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
}
