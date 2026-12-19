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
class SitterIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void aSitterPlaysTheAccountButNotItsAccountDecisions() throws Exception {
        Player owner = newPlayer("sto");
        Player sitter = newPlayer("sts");
        Player stranger = newPlayer("stx");
        String base = "/api/v1/game/worlds/" + owner.worldId();

        perform(put(base + "/sitter").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + owner.name() + "\"}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SITTER_SELF"));
        JsonNode named = json(perform(put(base + "/sitter").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + sitter.name().toUpperCase() + "\"}"), owner).andExpect(status().isOk()));
        assertThat(named.get("sitter").get("name").asText()).isEqualTo(sitter.name());
        perform(put(base + "/sitter").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + stranger.name() + "\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SITTER_EXISTS"));

        JsonNode mine = json(perform(get(base + "/sitter"), sitter));
        assertThat(mine.get("sitting").get(0).get("ownerName").asText()).isEqualTo(owner.name());
        assertThat(mine.get("sitting").get(0).get("villages").asLong()).isEqualTo(1);

        // Playing the owner's account.
        assertThat(json(perform(get(base + "/me").header("X-Sit-As", owner.playerId()), sitter)).get("id").asText())
                .isEqualTo(owner.playerId());
        String village = "/api/v1/game/villages/" + owner.villageId();
        perform(get(village), stranger).andExpect(status().isNotFound());
        perform(patch(village).header("X-Sit-As", owner.playerId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Guardada\"}"), sitter).andExpect(status().isOk());
        assertThat(json(perform(get(village), owner)).get("name").asText()).isEqualTo("Guardada");
        perform(get(base + "/me").header("X-Sit-As", owner.playerId()), stranger)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SITTING_ENDED"));

        // Account decisions stay with the owner.
        perform(put(base + "/profile").header("X-Sit-As", owner.playerId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motto\":\"Oi\"}"), sitter)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SITTER_FORBIDDEN"));
        perform(post(base + "/vacation").header("X-Sit-As", owner.playerId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"days\":3}"), sitter)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SITTER_FORBIDDEN"));

        // The owner sees what the sitter did.
        JsonNode overview = json(perform(get(base + "/sitter"), owner));
        assertThat(overview.get("log").size()).isEqualTo(1);
        assertThat(overview.get("log").get(0).get("action").asText()).isEqualTo("Renomeou uma aldeia");
        assertThat(overview.get("log").get(0).get("sitterName").asText()).isEqualTo(sitter.name());

        // A sitter sits at most two accounts.
        Player second = newPlayer("st2");
        Player third = newPlayer("st3");
        perform(put(base + "/sitter").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + sitter.name() + "\"}"), second)
                .andExpect(status().isOk());
        perform(put(base + "/sitter").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + sitter.name() + "\"}"), third)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SITTER_LIMIT"));
        JsonNode left = json(perform(delete(base + "/sitting/" + second.playerId()), sitter).andExpect(status().isOk()));
        assertThat(left.get("sitting").size()).isEqualTo(1);

        // The owner takes the account back.
        JsonNode removed = json(perform(delete(base + "/sitter"), owner).andExpect(status().isOk()));
        assertThat(removed.get("sitter").isNull()).isTrue();
        perform(get(base + "/me").header("X-Sit-As", owner.playerId()), sitter)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SITTING_ENDED"));
        perform(get(village), sitter).andExpect(status().isNotFound());
        perform(get(village).header("X-Sit-As", owner.playerId()), sitter)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SITTING_ENDED"));
        assertThat(json(perform(get(base + "/me"), sitter)).get("id").asText()).isEqualTo(sitter.playerId());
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
