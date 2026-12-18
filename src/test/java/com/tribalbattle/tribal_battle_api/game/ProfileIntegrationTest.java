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
class ProfileIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void playersDesignACrestAndWriteAboutThemselves() throws Exception {
        Player owner = newPlayer("brasao");
        Player visitor = newPlayer("visita");
        String base = "/api/v1/game/worlds/" + owner.worldId() + "/profile";

        JsonNode initial = json(perform(get(base), owner).andExpect(status().isOk()));
        assertThat(initial.get("crest").get("shape").asText()).isEqualTo("HEATER");
        assertThat(initial.get("options").get("symbols").toString()).contains("WOLF");
        assertThat(initial.get("motto").isNull()).isTrue();

        perform(put(base).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"crest\":{\"shape\":\"STAR\",\"field\":1,\"pattern\":\"PLAIN\",\"accent\":2,\"symbol\":\"AXE\",\"symbolColor\":3}}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PROFILE_CREST"));
        perform(put(base).contentType(MediaType.APPLICATION_JSON).content("{\"motto\":\"" + "x".repeat(61) + "\"}"), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PROFILE_MOTTO"));

        JsonNode saved = json(perform(put(base).contentType(MediaType.APPLICATION_JSON).content(
                "{\"crest\":{\"shape\":\"kite\",\"field\":2,\"pattern\":\"CHEVRON\",\"accent\":5,\"symbol\":\"WOLF\",\"symbolColor\":7},"
                        + "\"motto\":\"  Firmes como a rocha  \",\"about\":\"Jogo à noite.\\nProcuro tribo.\"}"), owner)
                .andExpect(status().isOk()));
        assertThat(saved.get("crest").get("shape").asText()).isEqualTo("KITE");
        assertThat(saved.get("motto").asText()).isEqualTo("Firmes como a rocha");

        // Others see it on the profile and in the ranking.
        JsonNode profile = json(perform(get("/api/v1/game/players/" + owner.playerId()), visitor).andExpect(status().isOk()));
        assertThat(profile.get("crest").get("symbol").asText()).isEqualTo("WOLF");
        assertThat(profile.get("about").asText()).isEqualTo("Jogo à noite.\nProcuro tribo.");
        assertThat(profile.get("mine").asBoolean()).isFalse();
        assertThat(json(perform(get("/api/v1/game/players/" + owner.playerId()), owner)).get("mine").asBoolean()).isTrue();
        JsonNode ranking = json(perform(get("/api/v1/game/worlds/" + owner.worldId() + "/ranking"), visitor));
        boolean found = false;
        for (JsonNode row : ranking.get("players")) {
            assertThat(row.get("crest").get("shape").isTextual()).isTrue();
            if (row.get("playerId").asText().equals(owner.playerId())) {
                assertThat(row.get("crest").get("pattern").asText()).isEqualTo("CHEVRON");
                found = true;
            }
        }
        assertThat(found).isTrue();

        // Only the fields sent change; a blank text clears it.
        JsonNode cleared = json(perform(put(base).contentType(MediaType.APPLICATION_JSON).content("{\"about\":\"   \"}"), owner));
        assertThat(cleared.get("about").isNull()).isTrue();
        assertThat(cleared.get("motto").asText()).isEqualTo("Firmes como a rocha");
        assertThat(cleared.get("crest").get("shape").asText()).isEqualTo("KITE");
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
