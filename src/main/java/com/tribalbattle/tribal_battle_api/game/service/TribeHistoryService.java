package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.TribeHistoryDtos.TribeEventResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeHistoryDtos.TribeHistoryResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeEvent;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeEventRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** The tribe's history, read by its members. */
@Service
@RequiredArgsConstructor
public class TribeHistoryService {

    public static final int LIMIT = 100;

    private final GameAccess access;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeEventRepository eventRepository;

    @Transactional(readOnly = true)
    public TribeHistoryResponse history(String authorizationHeader, UUID tribeId, String filter) {
        AppUser user = access.requireUser(authorizationHeader);
        GameTribe tribe = tribeRepository.findById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
        var me = access.requirePlayer(user, tribe.getWorldId());
        boolean member = memberRepository.findById(me.getId()).map(m -> m.getTribeId().equals(tribeId)).orElse(false);
        if (!member) {
            throw GameException.notFound("TRIBE_NOT_MEMBER", "Só membros da tribo veem o histórico.");
        }
        String key = filter == null || filter.isBlank() ? "ALL" : filter.trim().toUpperCase(Locale.ROOT);
        if (!key.equals("ALL") && !TribeHistory.FILTERS.containsKey(key)) {
            throw GameException.badRequest("TRIBE_HISTORY_FILTER", "Filtro de histórico inválido.");
        }
        PageRequest page = PageRequest.of(0, LIMIT);
        List<GameTribeEvent> latest = eventRepository.findAllByTribeIdOrderByCreatedAtDescIdDesc(tribeId, page);
        List<GameTribeEvent> rows = key.equals("ALL") ? latest
                : eventRepository.findAllByTribeIdAndKindInOrderByCreatedAtDescIdDesc(tribeId, TribeHistory.FILTERS.get(key), page);
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("ALL", (long) latest.size());
        for (String name : List.of("MEMBERS", "WAR", "DIPLOMACY", "SKILLS")) {
            List<String> kinds = TribeHistory.FILTERS.get(name);
            counts.put(name, latest.stream().filter(e -> kinds.contains(e.getKind())).count());
        }
        return new TribeHistoryResponse(key, rows.stream().map(TribeHistoryService::toResponse).toList(), counts);
    }

    private static TribeEventResponse toResponse(GameTribeEvent e) {
        return new TribeEventResponse(e.getId(), e.getKind(), e.getText(), e.getPlayerId(), e.getX(), e.getY(), e.getCreatedAt());
    }
}
