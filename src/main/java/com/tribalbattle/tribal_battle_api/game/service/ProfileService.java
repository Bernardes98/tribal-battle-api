package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.CrestDto;
import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.CrestOptions;
import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.CrestRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.ProfileRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.ProfileResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Crest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** The player's own coat of arms, motto and "about me" text. */
@Service
@RequiredArgsConstructor
public class ProfileService {

    public static final int MAX_MOTTO = 60;
    public static final int MAX_ABOUT = 500;
    private static final CrestOptions OPTIONS = new CrestOptions(Crest.SHAPES, Crest.PATTERNS, Crest.SYMBOLS, Crest.COLORS,
            MAX_MOTTO, MAX_ABOUT);

    private final GameAccess access;
    private final WordFilter wordFilter;
    private final GamePlayerRepository playerRepository;

    @Transactional(readOnly = true)
    public ProfileResponse profile(String authorizationHeader, UUID worldId) {
        return response(access.requirePlayer(access.requireUser(authorizationHeader), worldId));
    }

    @Transactional
    public ProfileResponse update(String authorizationHeader, UUID worldId, ProfileRequest request) {
        GamePlayer player = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        access.requireNotSitting();
        if (request == null) {
            throw GameException.badRequest("PROFILE_EMPTY", "Nada para salvar.");
        }
        if (request.crest() != null) {
            CrestRequest c = request.crest();
            Crest crest = Crest.of(c.shape(), c.field(), c.pattern(), c.accent(), c.symbol(), c.symbolColor());
            if (crest == null) {
                throw GameException.badRequest("PROFILE_CREST", "Brasão inválido.");
            }
            player.setCrest(crest.format());
        }
        if (request.motto() != null) {
            player.setMotto(wordFilter.clean(clean(request.motto(), MAX_MOTTO, "PROFILE_MOTTO", "O lema tem no máximo " + MAX_MOTTO + " caracteres.")));
        }
        if (request.about() != null) {
            player.setAbout(wordFilter.clean(clean(request.about(), MAX_ABOUT, "PROFILE_ABOUT", "O texto tem no máximo " + MAX_ABOUT + " caracteres.")));
        }
        playerRepository.save(player);
        return response(player);
    }

    /** Trims, drops control characters except line breaks, and stores blank as null. */
    private static String clean(String value, int max, String code, String message) {
        String text = value.replaceAll("[\\p{Cntrl}&&[^\\n]]", "").replaceAll("\\n{3,}", "\n\n").trim();
        if (text.length() > max) {
            throw GameException.badRequest(code, message);
        }
        return text.isEmpty() ? null : text;
    }

    private static ProfileResponse response(GamePlayer player) {
        return new ProfileResponse(player.getId(), player.getName(), CrestDto.of(Crest.parse(player.getCrest(), player.getId())), player.getMotto(),
                player.getAbout(), OPTIONS);
    }
}
