package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.TribeSkillDtos.DonationRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeSkillDtos.DonorResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeSkillDtos.TribeSkillResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeSkillDtos.TribeSkillsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.TribeSkill;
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

/** Tribe treasury (member donations) and the skills bought with it. */
@Service
@RequiredArgsConstructor
public class TribeSkillService {

    public static final long MIN_DONATION = 100;

    private final GameAccess access;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GamePlayerRepository playerRepository;
    private final TribeBonusSync bonusSync;
    private final TribeChatLog tribeChat;
    private final TribeHistory history;
    private final TribePermissions permissions;

    @Transactional(readOnly = true)
    public TribeSkillsResponse skills(String authorizationHeader, UUID tribeId) {
        GameTribe tribe = requireTribe(tribeId);
        GamePlayer me = me(authorizationHeader, tribe.getWorldId());
        GameTribeMember member = membership(me, tribe);
        return response(tribe, member);
    }

    @Transactional
    public TribeSkillsResponse donate(String authorizationHeader, UUID tribeId, DonationRequest request) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, request.villageId());
        GameAccess.requireOpen(context.world());
        GameTribe tribe = tribeRepository.lockById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
        GameTribeMember member = membership(context.player(), tribe);

        long total = request.wood() + request.stone() + request.iron();
        if (total < MIN_DONATION) {
            throw GameException.badRequest("TRIBE_DONATION_TOO_SMALL", "Doe pelo menos " + MIN_DONATION + " recursos.");
        }
        GameVillage village = context.village();
        Resources amount = new Resources(request.wood(), request.stone(), request.iron());
        if (!VillageEngine.canAfford(village, amount)) {
            throw GameException.conflict("NOT_ENOUGH_RESOURCES", "Recursos insuficientes.");
        }
        VillageEngine.pay(village, amount);
        tribe.setTreasury(tribe.getTreasury() + total);
        member.setDonated(member.getDonated() + total);
        tribeChat.system(tribe.getId(), context.player().getName() + " doou " + format(total) + " recursos ao tesouro da tribo.");
        return response(tribe, member);
    }

    @Transactional
    public TribeSkillsResponse upgrade(String authorizationHeader, UUID tribeId, String skillName) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GameTribe tribe = tribeRepository.lockById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
        GameWorld world = access.requireWorld(tribe.getWorldId());
        GameAccess.requireOpen(world);
        GamePlayer me = access.requirePlayer(user, tribe.getWorldId());
        GameTribeMember member = membership(me, tribe);
        permissions.require(member, com.tribalbattle.tribal_battle_api.game.rules.TribePermission.TREASURY);
        TribeSkill skill;
        try {
            skill = TribeSkill.valueOf(skillName.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("TRIBE_SKILL_UNKNOWN", "Habilidade desconhecida.");
        }
        int level = level(tribe, skill);
        if (level >= TribeSkill.MAX_LEVEL) {
            throw GameException.conflict("TRIBE_SKILL_MAX", "Esta habilidade já está no nível máximo.");
        }
        long cost = skill.cost(level + 1);
        if (tribe.getTreasury() < cost) {
            throw GameException.conflict("TRIBE_TREASURY_LOW", "O tesouro não tem recursos suficientes.");
        }
        tribe.setTreasury(tribe.getTreasury() - cost);
        setLevel(tribe, skill, level + 1);
        tribeRepository.flush();
        bonusSync.refresh(world, memberRepository.findAllByTribeId(tribe.getId()).stream()
                .map(GameTribeMember::getPlayerId).toList(), access.now());
        tribeChat.system(tribe.getId(), me.getName() + " subiu " + skill.label() + " para o nível " + (level + 1) + ".");
        history.record(tribe.getId(), TribeHistory.Kind.SKILL,
                me.getName() + " subiu " + skill.label() + " para o nível " + (level + 1) + " (" + format(cost) + " do tesouro).", me.getId());
        return response(tribe, member);
    }

    // --------------------------------------------------------------- helpers

    public static int level(GameTribe tribe, TribeSkill skill) {
        return switch (skill) {
            case HARVEST -> tribe.getSkillHarvest();
            case DEFENSE -> tribe.getSkillDefense();
            case ATTACK -> tribe.getSkillAttack();
        };
    }

    private static void setLevel(GameTribe tribe, TribeSkill skill, int level) {
        switch (skill) {
            case HARVEST -> tribe.setSkillHarvest(level);
            case DEFENSE -> tribe.setSkillDefense(level);
            case ATTACK -> tribe.setSkillAttack(level);
        }
    }

    private TribeSkillsResponse response(GameTribe tribe, GameTribeMember viewer) {
        List<TribeSkillResponse> skills = java.util.Arrays.stream(TribeSkill.values()).map(skill -> {
            int level = level(tribe, skill);
            return new TribeSkillResponse(
                    skill.name(), skill.label(), skill.effect(), level, TribeSkill.MAX_LEVEL,
                    skill.perLevel(), skill.bonus(level),
                    level >= TribeSkill.MAX_LEVEL ? null : skill.cost(level + 1));
        }).toList();

        List<GameTribeMember> members = memberRepository.findAllByTribeId(tribe.getId());
        Map<UUID, GamePlayer> players = playerRepository.findAllById(members.stream().map(GameTribeMember::getPlayerId).toList())
                .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        List<DonorResponse> donors = members.stream()
                .filter(m -> players.containsKey(m.getPlayerId()))
                .sorted(Comparator.comparingLong(GameTribeMember::getDonated).reversed()
                        .thenComparing(m -> players.get(m.getPlayerId()).getName()))
                .map(m -> new DonorResponse(m.getPlayerId(), players.get(m.getPlayerId()).getName(), m.getDonated(),
                        m.getPlayerId().equals(viewer.getPlayerId())))
                .toList();
        return new TribeSkillsResponse(tribe.getId(), tribe.getTreasury(), permissions.has(viewer, com.tribalbattle.tribal_battle_api.game.rules.TribePermission.TREASURY), skills, donors);
    }

    private GameTribeMember membership(GamePlayer player, GameTribe tribe) {
        return memberRepository.findById(player.getId())
                .filter(m -> m.getTribeId().equals(tribe.getId()))
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_MEMBER", "Você não é membro desta tribo."));
    }

    private GamePlayer me(String authorizationHeader, UUID worldId) {
        return access.requirePlayer(access.requireUser(authorizationHeader), worldId);
    }

    private GameTribe requireTribe(UUID tribeId) {
        return tribeRepository.findById(tribeId)
                .orElseThrow(() -> GameException.notFound("TRIBE_NOT_FOUND", "Tribo não encontrada."));
    }

    private static String format(long value) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("pt-BR")).format(value);
    }
}
