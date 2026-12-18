package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.AssignRequest;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.BuildingOption;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.StepRequest;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.StepResponse;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.TemplateRequest;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.TemplateResponse;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.TemplateVillage;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.TemplatesResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameBuildTemplate;
import com.tribalbattle.tribal_battle_api.game.entity.GameBuildTemplate.Step;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameBuildTemplateRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Build templates: ordered build plans that villages follow on their own. */
@Service
@RequiredArgsConstructor
public class BuildTemplateService {

    public static final int MAX_TEMPLATES = 10;
    public static final int MAX_STEPS = 100;
    public static final int MAX_NAME = 30;

    private final GameAccess access;
    private final GameBuildTemplateRepository templateRepository;
    private final GameVillageRepository villageRepository;
    private final MissionTracker missionTracker;

    @Transactional
    public TemplatesResponse overview(String authorizationHeader, UUID worldId) {
        GamePlayer player = player(authorizationHeader, worldId);
        return response(player, access.requireWorld(worldId), access.now());
    }

    @Transactional
    public TemplatesResponse create(String authorizationHeader, UUID worldId, TemplateRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        if (templateRepository.countByPlayerId(player.getId()) >= MAX_TEMPLATES) {
            throw GameException.conflict("TEMPLATE_LIMIT", "Você pode ter até " + MAX_TEMPLATES + " modelos.");
        }
        GameBuildTemplate template = GameBuildTemplate.builder()
                .playerId(player.getId())
                .name(name(request.name()))
                .steps(steps(request.steps()))
                .createdAt(access.now())
                .build();
        templateRepository.save(template);
        return response(player, access.requireWorld(worldId), access.now());
    }

    @Transactional
    public TemplatesResponse update(String authorizationHeader, UUID worldId, UUID templateId, TemplateRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameBuildTemplate template = owned(player, templateId);
        template.setName(name(request.name()));
        template.getSteps().clear();
        template.getSteps().addAll(steps(request.steps()));
        templateRepository.saveAndFlush(template);
        return response(player, access.requireWorld(worldId), access.now());
    }

    @Transactional
    public TemplatesResponse delete(String authorizationHeader, UUID worldId, UUID templateId) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameBuildTemplate template = owned(player, templateId);
        villageRepository.detachTemplate(template.getId());
        templateRepository.delete(template);
        templateRepository.flush();
        return response(player, access.requireWorld(worldId), access.now());
    }

    /** Attaches a template to a village (or detaches with null) and queues what it can right away. */
    @Transactional
    public TemplatesResponse assign(String authorizationHeader, UUID worldId, UUID villageId, AssignRequest request) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        if (!context.world().getId().equals(worldId)) {
            throw GameAccess.villageNotFound();
        }
        GameVillage village = context.village();
        if (request.templateId() == null) {
            village.setBuildTemplateId(null);
        } else {
            GameAccess.requireOpen(context.world());
            GameBuildTemplate template = owned(context.player(), request.templateId());
            village.setBuildTemplateId(template.getId());
            int queued = BuildTemplatePlanner.fill(village, template.getSteps(),
                    GameService.buildSpeed(context.world(), context.now()), context.now());
            missionTracker.add(village.getPlayerId(), Missions.Metric.BUILD, queued, context.now());
        }
        villageRepository.saveAndFlush(village);
        return response(context.player(), context.world(), context.now());
    }

    // --------------------------------------------------------------- helpers

    private TemplatesResponse response(GamePlayer player, GameWorld world, Instant now) {
        List<GameBuildTemplate> templates = templateRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        Map<UUID, GameBuildTemplate> byId = new HashMap<>();
        templates.forEach(t -> byId.put(t.getId(), t));
        List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());

        Map<UUID, Integer> uses = new HashMap<>();
        List<TemplateVillage> rows = new ArrayList<>();
        for (GameVillage village : villages) {
            VillageEngine.synchronize(village, world.getSpeed(), now);
            GameBuildTemplate template = village.getBuildTemplateId() == null ? null : byId.get(village.getBuildTemplateId());
            StepResponse next = null;
            String blocker = null;
            int done = 0;
            int total = 0;
            if (template != null) {
                uses.merge(template.getId(), 1, Integer::sum);
                List<Step> steps = template.getSteps();
                Step step = BuildTemplatePlanner.nextStep(village, steps);
                next = step == null ? null : step(step);
                blocker = BuildTemplatePlanner.blocker(village, steps);
                total = steps.size();
                for (Step s : steps) {
                    if (VillageEngine.queuedLevel(village, s.getBuilding()) >= Math.min(s.getLevel(), s.getBuilding().maxLevel())) {
                        done++;
                    }
                }
            }
            rows.add(new TemplateVillage(
                    new VillageRefResponse(village.getId(), village.getName(), village.getX(), village.getY(), player.getName()),
                    template == null ? null : template.getId(),
                    next, blocker, done, total, village.getBuildOrders().size()));
        }

        List<TemplateResponse> list = templates.stream()
                .map(t -> new TemplateResponse(t.getId(), t.getName(),
                        t.getSteps().stream().map(BuildTemplateService::step).toList(),
                        uses.getOrDefault(t.getId(), 0)))
                .toList();
        List<BuildingOption> buildings = Arrays.stream(BuildingType.values())
                .map(b -> new BuildingOption(b.name(), b.label(), b.maxLevel()))
                .toList();
        return new TemplatesResponse(MAX_TEMPLATES, MAX_STEPS, list, rows, buildings);
    }

    private static StepResponse step(Step step) {
        return new StepResponse(step.getBuilding().name(), step.getBuilding().label(), step.getLevel());
    }

    private GamePlayer player(String authorizationHeader, UUID worldId) {
        GamePlayer player = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        access.catchUp();
        return player;
    }

    private GameBuildTemplate owned(GamePlayer player, UUID templateId) {
        return templateRepository.findById(templateId)
                .filter(t -> t.getPlayerId().equals(player.getId()))
                .orElseThrow(() -> GameException.notFound("TEMPLATE_NOT_FOUND", "Modelo não encontrado."));
    }

    private static String name(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            throw GameException.badRequest("TEMPLATE_NAME", "O nome do modelo deve ter de 1 a " + MAX_NAME + " letras.");
        }
        return name;
    }

    private static List<Step> steps(List<StepRequest> raw) {
        if (raw == null || raw.isEmpty() || raw.size() > MAX_STEPS) {
            throw GameException.badRequest("TEMPLATE_STEPS", "O modelo deve ter de 1 a " + MAX_STEPS + " passos.");
        }
        List<Step> steps = new ArrayList<>();
        for (StepRequest request : raw) {
            BuildingType building;
            try {
                building = BuildingType.valueOf(request.building().trim().toUpperCase(Locale.ROOT));
            } catch (RuntimeException exception) {
                throw GameException.badRequest("TEMPLATE_STEP_INVALID", "Edifício desconhecido no modelo.");
            }
            if (request.level() < 1 || request.level() > building.maxLevel()) {
                throw GameException.badRequest("TEMPLATE_STEP_INVALID",
                        building.label() + " vai do nível 1 ao " + building.maxLevel() + ".");
            }
            steps.add(new Step(building, request.level()));
        }
        return steps;
    }
}
