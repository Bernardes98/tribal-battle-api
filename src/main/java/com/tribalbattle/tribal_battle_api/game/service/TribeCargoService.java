package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.TribeCargoDtos.CargoRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeCargoDtos.CargoResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeCargoDtos.CargosResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeCargoDtos.PermissionInfo;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeCargo;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember.Role;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeCargoRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.rules.TribePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** Cargos: titles the founder creates, each with a set of permissions, handed out to members. */
@Service
@RequiredArgsConstructor
public class TribeCargoService {

    public static final int MAX_CARGOS = 10;

    /** Suggested on first visit; the founder can rename, change or delete them. */
    private static final Map<String, Set<TribePermission>> DEFAULTS = defaults();

    private final GameAccess access;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeCargoRepository cargoRepository;
    private final GamePlayerRepository playerRepository;
    private final TribeService tribeService;
    private final TribeHistory history;
    private final TribeChatLog tribeChat;

    private static Map<String, Set<TribePermission>> defaults() {
        Map<String, Set<TribePermission>> map = new LinkedHashMap<>();
        map.put("Diplomata", EnumSet.of(TribePermission.DIPLOMACY));
        map.put("Recrutador", EnumSet.of(TribePermission.RECRUIT));
        map.put("Moderador do fórum", EnumSet.of(TribePermission.FORUM, TribePermission.CIRCULAR));
        map.put("Tesoureiro", EnumSet.of(TribePermission.TREASURY));
        return map;
    }

    @Transactional
    public CargosResponse list(String authorizationHeader, UUID tribeId) {
        Member me = member(authorizationHeader, tribeId);
        GameTribe tribe = me.tribe();
        if (!tribe.isCargosSeeded()) {
            seed(tribe);
        }
        return response(tribe, me.member());
    }

    @Transactional
    public CargosResponse create(String authorizationHeader, UUID tribeId, CargoRequest request) {
        Member me = founder(authorizationHeader, tribeId);
        if (!me.tribe().isCargosSeeded()) {
            seed(me.tribe());
        }
        if (cargoRepository.countByTribeId(tribeId) >= MAX_CARGOS) {
            throw GameException.conflict("TRIBE_CARGO_LIMIT", "A tribo já tem " + MAX_CARGOS + " cargos.");
        }
        String name = cleanName(request.name());
        if (cargoRepository.existsByTribeIdAndNameIgnoreCase(tribeId, name)) {
            throw GameException.conflict("TRIBE_CARGO_EXISTS", "Já existe um cargo com esse nome.");
        }
        GameTribeCargo cargo = GameTribeCargo.builder()
                .tribeId(tribeId)
                .name(name)
                .createdAt(access.now())
                .build();
        cargo.setPermissionSet(parse(request.permissions()));
        cargoRepository.save(cargo);
        history.record(tribeId, TribeHistory.Kind.ROLE, me.player().getName() + " criou o cargo " + name
                + describe(cargo.permissionSet()) + ".", me.player().getId());
        return response(me.tribe(), me.member());
    }

    @Transactional
    public CargosResponse update(String authorizationHeader, UUID cargoId, CargoRequest request) {
        GameTribeCargo cargo = cargoRepository.findById(cargoId).orElseThrow(TribeCargoService::notFound);
        Member me = founder(authorizationHeader, cargo.getTribeId());
        String name = cleanName(request.name());
        if (!name.equalsIgnoreCase(cargo.getName()) && cargoRepository.existsByTribeIdAndNameIgnoreCase(cargo.getTribeId(), name)) {
            throw GameException.conflict("TRIBE_CARGO_EXISTS", "Já existe um cargo com esse nome.");
        }
        String oldName = cargo.getName();
        Set<TribePermission> before = cargo.permissionSet();
        Set<TribePermission> after = parse(request.permissions());
        cargo.setName(name);
        cargo.setPermissionSet(after);
        if (!oldName.equals(name) || !before.equals(after)) {
            String text = oldName.equals(name)
                    ? me.player().getName() + " mudou as permissões do cargo " + name + describe(after) + "."
                    : me.player().getName() + " renomeou o cargo " + oldName + " para " + name + describe(after) + ".";
            history.record(cargo.getTribeId(), TribeHistory.Kind.ROLE, text, me.player().getId());
        }
        return response(me.tribe(), me.member());
    }

    @Transactional
    public CargosResponse delete(String authorizationHeader, UUID cargoId) {
        GameTribeCargo cargo = cargoRepository.findById(cargoId).orElseThrow(TribeCargoService::notFound);
        Member me = founder(authorizationHeader, cargo.getTribeId());
        memberRepository.findAllByTribeId(cargo.getTribeId()).stream()
                .filter(m -> cargoId.equals(m.getCargoId()))
                .forEach(m -> m.setCargoId(null));
        memberRepository.flush();
        cargoRepository.delete(cargo);
        history.record(cargo.getTribeId(), TribeHistory.Kind.ROLE,
                me.player().getName() + " removeu o cargo " + cargo.getName() + ".", me.player().getId());
        return response(me.tribe(), me.member());
    }

    @Transactional
    public TribeResponse assign(String authorizationHeader, UUID tribeId, UUID playerId, UUID cargoId) {
        Member me = founder(authorizationHeader, tribeId);
        GameTribeMember target = memberRepository.findById(playerId)
                .filter(m -> m.getTribeId().equals(tribeId))
                .orElseThrow(() -> GameException.notFound("TRIBE_MEMBER_NOT_FOUND", "Membro não encontrado."));
        GameTribeCargo cargo = null;
        if (cargoId != null) {
            cargo = cargoRepository.findById(cargoId)
                    .filter(c -> c.getTribeId().equals(tribeId))
                    .orElseThrow(TribeCargoService::notFound);
        }
        UUID before = target.getCargoId();
        if (before == null ? cargoId == null : before.equals(cargoId)) {
            return tribeService.view(tribeId, me.player());
        }
        target.setCargoId(cargoId);
        String name = playerRepository.findById(playerId).map(GamePlayer::getName).orElse("?");
        String by = me.player().getName();
        String text;
        if (cargo != null) {
            text = name + " recebeu o cargo " + cargo.getName() + " de " + by + ".";
        } else {
            String old = cargoRepository.findById(before).map(GameTribeCargo::getName).orElse("?");
            text = name + " deixou o cargo " + old + " por decisão de " + by + ".";
        }
        history.record(tribeId, TribeHistory.Kind.ROLE, text, playerId);
        tribeChat.system(tribeId, text);
        return tribeService.view(tribeId, me.player());
    }

    // ---------------------------------------------------------------- helpers

    private void seed(GameTribe tribe) {
        var now = access.now();
        int i = 0;
        for (Map.Entry<String, Set<TribePermission>> entry : DEFAULTS.entrySet()) {
            GameTribeCargo cargo = GameTribeCargo.builder()
                    .tribeId(tribe.getId())
                    .name(entry.getKey())
                    // Keep the suggested order stable.
                    .createdAt(now.plusMillis(i++))
                    .build();
            cargo.setPermissionSet(entry.getValue());
            cargoRepository.save(cargo);
        }
        tribe.setCargosSeeded(true);
        tribeRepository.save(tribe);
    }

    private CargosResponse response(GameTribe tribe, GameTribeMember viewer) {
        List<GameTribeMember> members = memberRepository.findAllByTribeId(tribe.getId());
        Map<UUID, Long> counts = members.stream().filter(m -> m.getCargoId() != null)
                .collect(Collectors.groupingBy(GameTribeMember::getCargoId, Collectors.counting()));
        List<CargoResponse> cargos = cargoRepository.findAllByTribeIdOrderByCreatedAtAscNameAsc(tribe.getId()).stream()
                .map(c -> new CargoResponse(c.getId(), c.getName(),
                        c.permissionSet().stream().map(Enum::name).toList(),
                        counts.getOrDefault(c.getId(), 0L).intValue()))
                .toList();
        List<PermissionInfo> catalog = Arrays.stream(TribePermission.values())
                .map(p -> new PermissionInfo(p.name(), p.label()))
                .toList();
        return new CargosResponse(tribe.getId(), cargos, catalog, viewer.getRole() == Role.FOUNDER, MAX_CARGOS);
    }

    private static Set<TribePermission> parse(List<String> names) {
        Set<TribePermission> set = EnumSet.noneOf(TribePermission.class);
        if (names == null) {
            return set;
        }
        for (String name : names) {
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                set.add(TribePermission.valueOf(name.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException exception) {
                throw GameException.badRequest("TRIBE_CARGO_PERMISSION", "Permissão desconhecida: " + name + ".");
            }
        }
        return set;
    }

    private static String describe(Set<TribePermission> permissions) {
        if (permissions.isEmpty()) {
            return " (sem permissões)";
        }
        return " (" + permissions.stream().sorted().map(TribePermission::label).collect(Collectors.joining(", ")) + ")";
    }

    private static String cleanName(String raw) {
        String name = raw == null ? "" : raw.strip().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > 30) {
            throw GameException.badRequest("TRIBE_CARGO_NAME", "O nome do cargo precisa ter de 1 a 30 letras.");
        }
        return name;
    }

    private static GameException notFound() {
        return GameException.notFound("TRIBE_CARGO_NOT_FOUND", "Cargo não encontrado.");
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

    private Member founder(String authorizationHeader, UUID tribeId) {
        Member me = member(authorizationHeader, tribeId);
        if (me.member().getRole() != Role.FOUNDER) {
            throw GameException.conflict("TRIBE_FOUNDER_ONLY", "Só o fundador cuida dos cargos.");
        }
        return me;
    }
}
