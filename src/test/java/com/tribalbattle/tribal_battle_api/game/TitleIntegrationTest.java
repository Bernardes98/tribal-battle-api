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

import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;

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
class TitleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void medalsUnlockTitlesThatShowNextToTheName() throws Exception {
        Player owner = newPlayer("titulo");
        Player visitor = newPlayer("olhar");
        String base = "/api/v1/game/worlds/" + owner.worldId() + "/achievements";

        JsonNode initial = json(perform(get(base), owner).andExpect(status().isOk()));
        assertThat(initial.get("activeTitle").isNull()).isTrue();
        JsonNode growing = find(initial, "GROWING");
        assertThat(growing.get("tier").asText()).isEqualTo("BRONZE");
        assertThat(growing.get("title").asText()).isEqualTo("Raiz Funda");
        assertThat(growing.get("unlockedAt").isNull()).isTrue();

        // A title needs its medal first.
        perform(put(base + "/title").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"GROWING\"}"), owner)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TITLE_LOCKED"));
        perform(put(base + "/title").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"NOPE\"}"), owner)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TITLE_NOT_FOUND"));

        // 1.000 points unlock "Aldeia crescida".
        var village = villageRepository.findById(UUID.fromString(owner.villageId())).orElseThrow();
        village.setPoints(1_200);
        villageRepository.saveAndFlush(village);
        JsonNode unlocked = json(perform(get(base), owner));
        assertThat(find(unlocked, "GROWING").get("unlockedAt").isNull()).isFalse();

        JsonNode chosen = json(perform(put(base + "/title").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"growing\"}"), owner).andExpect(status().isOk()));
        assertThat(chosen.get("activeTitle").asText()).isEqualTo("GROWING");

        JsonNode profile = json(perform(get("/api/v1/game/players/" + owner.playerId()), visitor).andExpect(status().isOk()));
        assertThat(profile.get("title").asText()).isEqualTo("Raiz Funda");
        JsonNode medals = json(perform(get("/api/v1/game/players/" + owner.playerId() + "/medals"), visitor).andExpect(status().isOk()));
        assertThat(medals.toString()).contains("\"tier\":\"BRONZE\"").contains("Raiz Funda");
        JsonNode ranking = json(perform(get("/api/v1/game/worlds/" + owner.worldId() + "/ranking"), visitor));
        boolean found = false;
        for (JsonNode row : ranking.get("players")) {
            if (row.get("playerId").asText().equals(owner.playerId())) {
                assertThat(row.get("title").asText()).isEqualTo("Raiz Funda");
                found = true;
            }
        }
        assertThat(found).isTrue();

        // A null code takes the title off.
        JsonNode cleared = json(perform(put(base + "/title").contentType(MediaType.APPLICATION_JSON).content("{\"code\":null}"), owner)
                .andExpect(status().isOk()));
        assertThat(cleared.get("activeTitle").isNull()).isTrue();
        assertThat(json(perform(get("/api/v1/game/players/" + owner.playerId()), visitor)).get("title").isNull()).isTrue();
    }

    private static JsonNode find(JsonNode achievements, String code) {
        for (JsonNode a : achievements.get("achievements")) {
            if (a.get("code").asText().equals(code)) {
                return a;
            }
        }
        throw new AssertionError("no " + code);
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
