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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class SettingsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void preferencesStartWithDefaultsAndFollowThePlayer() throws Exception {
        Player me = newPlayer("ajustes");
        Player other = newPlayer("outro");
        String base = "/api/v1/game/worlds/" + me.worldId() + "/settings";

        JsonNode initial = json(perform(get(base), me).andExpect(status().isOk()));
        assertThat(initial.get("attacks").asBoolean()).isTrue();
        assertThat(initial.get("builds").asBoolean()).isFalse();
        assertThat(initial.get("sound").asText()).isEqualTo("OFF");
        assertThat(initial.get("reducedMotion").asBoolean()).isFalse();

        perform(put(base).contentType(MediaType.APPLICATION_JSON).content("{\"sound\":\"LOUD\"}"), me)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SETTINGS_SOUND"));

        // Only the fields sent change.
        JsonNode saved = json(perform(put(base).contentType(MediaType.APPLICATION_JSON)
                .content("{\"builds\":true,\"chat\":false,\"sound\":\"attacks\",\"reducedMotion\":true}"), me)
                .andExpect(status().isOk()));
        assertThat(saved.get("builds").asBoolean()).isTrue();
        assertThat(saved.get("chat").asBoolean()).isFalse();
        assertThat(saved.get("attacks").asBoolean()).isTrue();
        assertThat(saved.get("sound").asText()).isEqualTo("ATTACKS");

        JsonNode again = json(perform(get(base), me));
        assertThat(again).isEqualTo(saved);
        perform(put(base).contentType(MediaType.APPLICATION_JSON).content("{\"attacks\":false}"), me)
                .andExpect(jsonPath("$.attacks").value(false)).andExpect(jsonPath("$.reducedMotion").value(true));

        // Someone else's are their own.
        JsonNode theirs = json(perform(get("/api/v1/game/worlds/" + other.worldId() + "/settings"), other));
        assertThat(theirs.get("builds").asBoolean()).isFalse();
        assertThat(theirs.get("attacks").asBoolean()).isTrue();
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
