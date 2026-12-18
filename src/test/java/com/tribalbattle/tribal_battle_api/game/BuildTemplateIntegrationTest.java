package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.service.BuildTemplateRunner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class BuildTemplateIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private BuildTemplateRunner runner;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    private static final String PLAN = "{\"name\":\"Economia\",\"steps\":["
            + "{\"building\":\"LUMBER_CAMP\",\"level\":3},"
            + "{\"building\":\"WAREHOUSE\",\"level\":3}]}";

    @Test
    void villagesFollowTheirTemplateOnTheirOwn() throws Exception {
        Player owner = newPlayer("modelo");
        Player other = newPlayer("vizinho");
        String base = "/api/v1/game/worlds/" + owner.worldId() + "/build-templates";

        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \",\"steps\":[{\"building\":\"HALL\",\"level\":2}]}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TEMPLATE_NAME"));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"steps\":[]}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TEMPLATE_STEPS"));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"steps\":[{\"building\":\"CASTLE\",\"level\":2}]}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TEMPLATE_STEP_INVALID"));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\",\"steps\":[{\"building\":\"HALL\",\"level\":99}]}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TEMPLATE_STEP_INVALID"));

        JsonNode state = json(perform(post(base).contentType(MediaType.APPLICATION_JSON).content(PLAN), owner).andExpect(status().isOk()));
        assertThat(state.get("templates").size()).isEqualTo(1);
        String templateId = state.get("templates").get(0).get("id").asText();
        assertThat(state.get("templates").get(0).get("steps").get(0).get("label").asText()).isEqualTo("Serraria");
        assertThat(state.get("villages").get(0).get("templateId").isNull()).isTrue();
        assertThat(state.get("buildings").size()).isEqualTo(BuildingType.values().length);

        // Someone else's template is not found
        perform(put("/api/v1/game/worlds/" + other.worldId() + "/build-templates/villages/" + other.villageId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"templateId\":\"" + templateId + "\"}"), other)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TEMPLATE_NOT_FOUND"));

        GameVillage village = villageRepository.findById(UUID.fromString(owner.villageId())).orElseThrow();
        int lumberStart = village.level(BuildingType.LUMBER_CAMP);
        int warehouseStart = village.level(BuildingType.WAREHOUSE);
        int needed = (3 - lumberStart) + (3 - warehouseStart);
        village.setWood(900.0);
        village.setStone(900.0);
        village.setIron(900.0);
        village.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(village);

        state = json(perform(put(base + "/villages/" + owner.villageId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"templateId\":\"" + templateId + "\"}"), owner)
                .andExpect(status().isOk()));
        JsonNode row = state.get("villages").get(0);
        assertThat(row.get("templateId").asText()).isEqualTo(templateId);
        assertThat(row.get("queue").asInt()).isEqualTo(Math.min(3, needed));
        assertThat(state.get("templates").get(0).get("villages").asInt()).isEqualTo(1);
        assertThat(json(perform(get("/api/v1/game/villages/" + owner.villageId()), owner))
                .get("buildQueue").get(0).get("building").asText()).isEqualTo("LUMBER_CAMP");

        // Time passes: the runner keeps building until the plan is done.
        for (int i = 0; i < 10; i++) {
            clock.advance(Duration.ofHours(2));
            village = villageRepository.findById(UUID.fromString(owner.villageId())).orElseThrow();
            village.setWood(5000.0);
            village.setStone(5000.0);
            village.setIron(5000.0);
            village.getBuildings().put(BuildingType.WAREHOUSE, Math.max(village.level(BuildingType.WAREHOUSE), 1));
            village.setResourcesUpdatedAt(clock.instant());
            villageRepository.save(village);
            runner.run(clock.instant());
        }
        JsonNode buildings = json(perform(get("/api/v1/game/villages/" + owner.villageId()), owner)).get("buildings");
        for (JsonNode b : buildings) {
            if (b.get("type").asText().equals("LUMBER_CAMP") || b.get("type").asText().equals("WAREHOUSE")) {
                assertThat(b.get("level").asInt()).as(b.get("type").asText()).isEqualTo(3);
            }
        }

        row = json(perform(get(base), owner)).get("villages").get(0);
        assertThat(row.get("next").isNull()).isTrue();
        assertThat(row.get("stepsDone").asInt()).isEqualTo(2);

        // Editing keeps the village on the template; deleting releases it.
        perform(put(base + "/" + templateId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Economia 2\",\"steps\":[{\"building\":\"LUMBER_CAMP\",\"level\":4}]}"), owner)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.templates[0].name").value("Economia 2"))
                .andExpect(jsonPath("$.villages[0].next.level").value(4));
        perform(delete(base + "/" + templateId), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.templates.length()").value(0));
        assertThat(villageRepository.findById(UUID.fromString(owner.villageId())).orElseThrow().getBuildTemplateId()).isNull();
    }

    private Player newPlayer(String prefix) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String token = objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + prefix + "\",\"email\":\"" + prefix + "-" + suffix + "@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
        String worldId = objectMapper.readTree(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getContentAsString()).get(0).get("id").asText();
        String name = prefix + suffix;
        JsonNode player = objectMapper.readTree(mockMvc.perform(post("/api/v1/game/worlds/" + worldId + "/join")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"" + name + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        return new Player(token, worldId, player.get("id").asText(), player.get("villages").get(0).get("id").asText(), name);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, Player player) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + player.token()));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
