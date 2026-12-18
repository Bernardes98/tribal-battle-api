package com.tribalbattle.tribal_battle_api.game;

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
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.VillageRef;
import com.tribalbattle.tribal_battle_api.game.service.ConquestRecorder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class WorldStatsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ConquestRecorder conquests;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void theWorldHasStatistics() throws Exception {
        Player ana = newPlayer("wsta");
        Player rival = newPlayer("wstr");
        String anaTribe = tribe(ana, "W");
        String rivalTribe = tribe(rival, "Z");
        clock.advance(java.time.Duration.ofHours(1));
        for (int i = 0; i < 6; i++) {
            conquests.record(UUID.fromString(ana.worldId()),
                    new VillageRef(UUID.randomUUID(), "Vila " + i, 400 + i, 400, UUID.fromString(rival.playerId()), rival.name()),
                    100 + i, UUID.fromString(ana.playerId()), clock.instant());
        }

        JsonNode stats = json(perform(get("/api/v1/game/worlds/" + ana.worldId() + "/stats"), ana).andExpect(status().isOk()));
        JsonNode overview = stats.get("overview");
        assertThat(overview.get("players").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(overview.get("tribes").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(overview.get("playersInTribes").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(overview.get("villages").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(overview.get("conquests24h").asLong()).isGreaterThanOrEqualTo(6);
        assertThat(overview.get("conquests7d").asLong()).isGreaterThanOrEqualTo(overview.get("conquests24h").asLong());
        assertThat(overview.get("averagePoints").asLong()).isPositive();
        assertThat(stats.get("windowDays").asInt()).isEqualTo(14);

        JsonNode top = stats.get("conquerors").get(0);
        assertThat(top.get("name").asText()).isEqualTo(ana.name());
        assertThat(top.get("conquests").asLong()).isEqualTo(6);
        assertThat(top.get("pointsTaken").asLong()).isEqualTo(615);
        assertThat(top.get("tribeTag").asText()).startsWith("W");

        JsonNode tribe = stats.get("tribes").get(0);
        assertThat(tribe.get("id").asText()).isEqualTo(anaTribe);
        assertThat(tribe.get("gained").asLong()).isEqualTo(6);
        assertThat(stats.get("tribes").toString()).doesNotContain(rivalTribe);

        JsonNode days = stats.get("days");
        assertThat(days.size()).isBetween(1, 14);
        assertThat(days.get(days.size() - 1).get("conquests").asLong()).isGreaterThanOrEqualTo(6);
        assertThat(stats.get("biggestVillage").get("points").asInt()).isPositive();
        assertThat(stats.get("continents").size()).isBetween(1, 6);
        assertThat(stats.get("continents").get(0).get("label").asText()).startsWith("K");

        mockMvc.perform(get("/api/v1/game/worlds/" + ana.worldId() + "/stats")).andExpect(status().isUnauthorized());
    }

    private String tribe(Player founder, String prefix) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        return json(perform(post("/api/v1/game/worlds/" + founder.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Recruta " + prefix + suffix + "\",\"tag\":\"" + prefix + suffix + "\"}"), founder)
                .andExpect(status().isCreated())).get("id").asText();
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

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }
}
