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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class ExpeditionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void anExpeditionGoesOutComesBackAndIsCollected() throws Exception {
        Player me = newPlayer("coletor");
        Player other = newPlayer("vizinho");
        String url = "/api/v1/game/worlds/" + me.worldId() + "/expeditions";

        JsonNode state = json(perform(get(url), me).andExpect(status().isOk()));
        assertThat(state.get("offers")).hasSize(3);
        assertThat(state.get("offers").get(0).get("durationSeconds").asLong()).isEqualTo(1800);
        assertThat(state.get("offers").get(1).get("durationSeconds").asLong()).isEqualTo(7200);
        assertThat(state.get("offers").get(2).get("durationSeconds").asLong()).isEqualTo(21600);
        assertThat(state.get("active").isNull()).isTrue();
        JsonNode reward = state.get("offers").get(0).get("reward");

        perform(post("/api/v1/game/villages/" + me.villageId() + "/expeditions/collect"), me)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXPEDITION_NONE"));
        perform(post(url + "/3/start"), me)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EXPEDITION_BAD_SLOT"));

        perform(post(url + "/0/start"), me).andExpect(status().isOk())
                .andExpect(jsonPath("$.active.slot").value(0))
                .andExpect(jsonPath("$.active.ready").value(false))
                .andExpect(jsonPath("$.active.reward.wood").value(reward.get("wood").asLong()));
        perform(post(url + "/2/start"), me)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXPEDITION_BUSY"));
        perform(post("/api/v1/game/villages/" + me.villageId() + "/expeditions/collect"), me)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EXPEDITION_NOT_READY"));

        clock.advance(Duration.ofMinutes(31));
        perform(get(url), me).andExpect(jsonPath("$.active.ready").value(true));
        // Only into one of your own villages.
        perform(post("/api/v1/game/villages/" + other.villageId() + "/expeditions/collect"), me)
                .andExpect(status().isNotFound());

        long woodBefore = json(perform(get("/api/v1/game/villages/" + me.villageId()), me)).get("resources").get("wood").asLong();
        JsonNode after = json(perform(post("/api/v1/game/villages/" + me.villageId() + "/expeditions/collect"), me)
                .andExpect(status().isOk()));
        assertThat(after.get("active").isNull()).isTrue();
        JsonNode village = json(perform(get("/api/v1/game/villages/" + me.villageId()), me));
        long cap = village.get("storageCapacity").asLong();
        assertThat(village.get("resources").get("wood").asLong())
                .isGreaterThanOrEqualTo(Math.min(cap, woodBefore + reward.get("wood").asLong()));

        // The other player is untouched.
        perform(get("/api/v1/game/worlds/" + other.worldId() + "/expeditions"), other).andExpect(jsonPath("$.active").doesNotExist());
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
