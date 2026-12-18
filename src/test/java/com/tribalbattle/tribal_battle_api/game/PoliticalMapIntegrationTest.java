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
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Continent;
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
class PoliticalMapIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void politicalMapListsPlayerVillagesWithTheirTribes() throws Exception {
        Player ana = newPlayer("pola");
        Player bia = newPlayer("polb");
        Player cid = newPlayer("polc");
        String tribeA = tribe(ana, "A");
        String tribeB = tribe(bia, "B");
        move(ana, 930, 930, 5000);
        move(bia, 940, 930, 4000);
        move(cid, 950, 930, 300);
        perform(put("/api/v1/game/tribes/" + tribeA + "/relations/" + tribeB).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ENEMY\"}"), ana).andExpect(status().isOk());

        JsonNode map = json(perform(get("/api/v1/game/worlds/" + ana.worldId() + "/political"), ana).andExpect(status().isOk()));
        assertThat(map.get("worldSize").asInt()).isEqualTo(1000);
        int a = -2;
        int b = -2;
        long previous = Long.MAX_VALUE;
        for (int i = 0; i < map.get("tribes").size(); i++) {
            JsonNode t = map.get("tribes").get(i);
            assertThat(t.get("points").asLong()).isLessThanOrEqualTo(previous);
            previous = t.get("points").asLong();
            if (t.get("id").asText().equals(tribeA)) {
                a = i;
                assertThat(t.get("relation").asText()).isEqualTo("MINE");
                assertThat(t.get("villages").asInt()).isEqualTo(1);
            }
            if (t.get("id").asText().equals(tribeB)) {
                b = i;
                assertThat(t.get("relation").asText()).isEqualTo("ENEMY");
            }
        }
        assertThat(a).isNotNegative();
        assertThat(b).isNotNegative();
        int seen = 0;
        for (JsonNode v : map.get("villages")) {
            if (v.get("y").asInt() != 930) {
                continue;
            }
            switch (v.get("x").asInt()) {
                case 930 -> { assertThat(v.get("tribe").asInt()).isEqualTo(a); seen++; }
                case 940 -> { assertThat(v.get("tribe").asInt()).isEqualTo(b); seen++; }
                case 950 -> { assertThat(v.get("tribe").asInt()).isEqualTo(-1); seen++; }
                default -> { }
            }
        }
        assertThat(seen).isEqualTo(3);
    }

    private void move(Player player, int x, int y, int points) {
        var village = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        village.setX(x);
        village.setY(y);
        village.setPoints(points);
        villageRepository.save(village);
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
