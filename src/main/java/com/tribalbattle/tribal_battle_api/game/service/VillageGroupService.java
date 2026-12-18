package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.VillageGroupDtos.GroupRequest;
import com.tribalbattle.tribal_battle_api.game.dto.VillageGroupDtos.GroupResponse;
import com.tribalbattle.tribal_battle_api.game.dto.VillageGroupDtos.GroupsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillageGroup;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageGroupRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Collator;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Village groups: a player sorts their own villages into named, coloured groups and filters the
 * village lists by them. A village can be in several groups; one that is lost drops out of them.
 */
@Service
@RequiredArgsConstructor
public class VillageGroupService {

    public static final int MAX_GROUPS = 20;
    public static final int MAX_NAME = 20;
    public static final List<String> COLORS = MarkerService.COLORS;

    private final GameAccess access;
    private final GameVillageGroupRepository repository;
    private final GameVillageRepository villageRepository;

    @Transactional(readOnly = true)
    public GroupsResponse list(String authorizationHeader, UUID worldId) {
        return response(player(authorizationHeader, worldId));
    }

    @Transactional
    public GroupsResponse create(String authorizationHeader, UUID worldId, GroupRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        if (repository.countByPlayerId(player.getId()) >= MAX_GROUPS) {
            throw GameException.conflict("GROUP_LIMIT", "Você já tem " + MAX_GROUPS + " grupos. Apague algum antes.");
        }
        String name = name(request.name());
        requireFreeName(player, name, null);
        GameVillageGroup group = GameVillageGroup.builder()
                .playerId(player.getId())
                .name(name)
                .color(color(request.color()))
                .createdAt(access.now())
                .build();
        if (request.villageIds() != null) {
            group.getVillageIds().addAll(ownVillages(player, request.villageIds()));
        }
        repository.save(group);
        return response(player);
    }

    @Transactional
    public GroupsResponse update(String authorizationHeader, UUID worldId, UUID groupId, GroupRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameVillageGroup group = own(player, groupId);
        if (request.name() != null) {
            String name = name(request.name());
            requireFreeName(player, name, groupId);
            group.setName(name);
        }
        if (request.color() != null) {
            group.setColor(color(request.color()));
        }
        if (request.villageIds() != null) {
            group.getVillageIds().clear();
            group.getVillageIds().addAll(ownVillages(player, request.villageIds()));
        }
        return response(player);
    }

    @Transactional
    public GroupsResponse delete(String authorizationHeader, UUID worldId, UUID groupId) {
        GamePlayer player = player(authorizationHeader, worldId);
        repository.delete(own(player, groupId));
        repository.flush();
        return response(player);
    }

    private GamePlayer player(String authorizationHeader, UUID worldId) {
        return access.requirePlayer(access.requireUser(authorizationHeader), worldId);
    }

    private GameVillageGroup own(GamePlayer player, UUID groupId) {
        return repository.findById(groupId)
                .filter(group -> group.getPlayerId().equals(player.getId()))
                .orElseThrow(() -> GameException.notFound("GROUP_NOT_FOUND", "Grupo não encontrado."));
    }

    private static String name(String raw) {
        String name = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw GameException.badRequest("GROUP_BAD_NAME", "Dê um nome de 1 a " + MAX_NAME + " letras.");
        }
        return name;
    }

    private static String color(String raw) {
        String color = raw == null ? COLORS.get(0) : raw.toLowerCase();
        if (!COLORS.contains(color)) {
            throw GameException.badRequest("GROUP_BAD_COLOR", "Escolha uma das cores da paleta.");
        }
        return color;
    }

    private void requireFreeName(GamePlayer player, String name, UUID except) {
        boolean taken = repository.findAllByPlayerId(player.getId()).stream()
                .anyMatch(group -> !group.getId().equals(except) && group.getName().equalsIgnoreCase(name));
        if (taken) {
            throw GameException.conflict("GROUP_NAME_TAKEN", "Você já tem um grupo com esse nome.");
        }
    }

    private Set<UUID> ownedIds(GamePlayer player) {
        return villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId()).stream()
                .map(GameVillage::getId)
                .collect(Collectors.toSet());
    }

    private Set<UUID> ownVillages(GamePlayer player, List<UUID> ids) {
        Set<UUID> owned = ownedIds(player);
        Set<UUID> wanted = new HashSet<>(ids);
        if (!owned.containsAll(wanted)) {
            throw GameException.badRequest("GROUP_NOT_YOUR_VILLAGE", "Só dá para agrupar as suas aldeias.");
        }
        return wanted;
    }

    private GroupsResponse response(GamePlayer player) {
        Collator collator = Collator.getInstance(Locale.forLanguageTag("pt-BR"));
        collator.setStrength(Collator.PRIMARY);
        // Villages are listed in founding order; ones the player lost are left out.
        List<UUID> order = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId()).stream()
                .map(GameVillage::getId)
                .toList();
        List<GroupResponse> groups = repository.findAllByPlayerId(player.getId()).stream()
                .sorted(Comparator.comparing(GameVillageGroup::getName, collator))
                .map(group -> new GroupResponse(group.getId(), group.getName(), group.getColor(),
                        order.stream().filter(group.getVillageIds()::contains).toList()))
                .toList();
        return new GroupsResponse(groups, COLORS, MAX_GROUPS);
    }
}
