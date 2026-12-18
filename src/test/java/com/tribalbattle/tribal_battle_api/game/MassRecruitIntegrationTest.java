package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class MassRecruitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void queuesInManyVillagesAndReportsEachOrder() throws Exception {
        Player owner = newPlayer("massa");
        Player other = newPlayer("outro");
        GameVillage first = village(owner);
        first.getBuildings().put(BuildingType.BARRACKS, 1);
        villageRepository.save(first);

        clock.advance(Duration.ofSeconds(1));
        int x = first.getX() + 3;
        while (villageRepository.existsByWorldIdAndXAndY(first.getWorldId(), x, first.getY())) {
            x++;
        }
        GameVillage second = GameVillage.builder()
                .worldId(first.getWorldId())
                .playerId(first.getPlayerId())
                .name("Segunda")
                .x(x)
                .y(first.getY())
                .build();
        VillageEngine.initialize(second, clock.instant());
        villageRepository.save(second);

        String base = "/api/v1/game/worlds/" + owner.worldId() + "/mass-recruit";
        JsonNode state = json(perform(get(base), owner).andExpect(status().isOk()));
        assertThat(state.get("villages")).hasSize(2);
        assertThat(state.get("villages").get(0).get("recruitOptions")).isNotEmpty();

        String body = "{\"orders\":["
                + order(first.getId().toString(), "LANCER", 5) + ","
                + order(first.getId().toString(), "LANCER", 9000) + ","
                + order(second.getId().toString(), "LANCER", 3) + ","
                + order(other.villageId(), "LANCER", 1) + "]}";
        JsonNode result = json(perform(post(base).contentType(MediaType.APPLICATION_JSON).content(body), owner)
                .andExpect(status().isOk()));
        assertThat(result.get("queued").asInt()).isEqualTo(1);
        assertThat(result.get("failed").asInt()).isEqualTo(3);
        JsonNode lines = result.get("lines");
        assertThat(lines.get(0).get("ok").asBoolean()).isTrue();
        assertThat(lines.get(0).get("villageName").asText()).isEqualTo(first.getName());
        assertThat(lines.get(1).get("ok").asBoolean()).isFalse();
        assertThat(lines.get(1).get("message").asText()).isNotBlank();
        assertThat(lines.get(2).get("ok").asBoolean()).isFalse();
        assertThat(lines.get(2).get("villageName").asText()).isEqualTo("Segunda");
        assertThat(lines.get(3).get("code").asText()).isEqualTo("VILLAGE_NOT_FOUND");

        // The returned state already shows the new order in the first village's queue.
        JsonNode firstVillage = result.get("state").get("villages").get(0);
        assertThat(firstVillage.get("recruitQueue")).hasSize(1);
        assertThat(firstVillage.get("recruitQueue").get(0).get("amount").asInt()).isEqualTo(5);

        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"orders\":[]}"), owner)
                .andExpect(status().isBadRequest());
    }

    private static String order(String villageId, String unit, int amount) {
        return "{\"villageId\":\"" + villageId + "\",\"unit\":\"" + unit + "\",\"amount\":" + amount + "}";
    }

    private GameVillage village(Player player) {
        return villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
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
