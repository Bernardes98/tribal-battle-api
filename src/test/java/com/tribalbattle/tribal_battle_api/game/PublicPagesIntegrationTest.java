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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class PublicPagesIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void theFrontPageOpensWithoutAnAccount() throws Exception {
        Player player = newPlayer("pub", null, null);
        clock.advance(java.time.Duration.ofMinutes(2)); // past the minute the answers are kept
        JsonNode overview = json(mockMvc.perform(get("/api/v1/public/overview")).andExpect(status().isOk()));
        assertThat(overview.get("accounts").asLong()).isPositive();
        assertThat(overview.get("activePlayers").asLong()).isPositive();
        assertThat(overview.get("worlds").size()).isPositive();
        JsonNode first = overview.get("worlds").get(0);
        assertThat(first.get("endedAt").isNull()).isTrue();
        assertThat(first.get("players").asLong()).isPositive();
        assertThat(overview.get("featuredWorldId").asText()).isEqualTo(first.get("id").asText());
        assertThat(overview.get("topPlayers").size()).isBetween(1, 10);
        overview.get("topPlayers").forEach(rank -> assertThat(rank.get("me").asBoolean()).isFalse());

        JsonNode ranking = json(mockMvc.perform(get("/api/v1/public/worlds/" + player.worldId() + "/ranking"))
                .andExpect(status().isOk()));
        assertThat(ranking.get("players").size()).isBetween(1, 50);
        boolean listed = false;
        for (JsonNode rank : ranking.get("players")) {
            listed |= rank.get("name").asText().equals(player.name());
        }
        assertThat(listed || ranking.get("players").size() == 50).isTrue();
        mockMvc.perform(get("/api/v1/public/worlds/" + UUID.randomUUID() + "/ranking")).andExpect(status().isNotFound());
    }

    private String register(String prefix, String suffix) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + prefix + "\",\"email\":\"" + prefix + "-" + suffix + "@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private Player newPlayer(String prefix, String device, String address) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String token = register(prefix, suffix);
        String worldId = objectMapper.readTree(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getContentAsString()).get(0).get("id").asText();
        String name = prefix + suffix;
        MockHttpServletRequestBuilder join = post("/api/v1/game/worlds/" + worldId + "/join")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + name + "\"}");
        if (device != null) {
            join = join.header("X-Device-Id", device);
        }
        JsonNode player = objectMapper.readTree(mockMvc.perform(join)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        return new Player(token, worldId, player.get("id").asText(), player.get("villages").get(0).get("id").asText(), name);
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }
}
