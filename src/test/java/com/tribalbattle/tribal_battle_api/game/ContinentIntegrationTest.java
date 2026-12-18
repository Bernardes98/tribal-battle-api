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
class ContinentIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void continentsAreNamedByTheTensOfYAndX() {
        assertThat(Continent.labelOf(512, 488)).isEqualTo("K45");
        assertThat(Continent.labelOf(5, 7)).isEqualTo("K00");
        assertThat(Continent.labelOf(999, 0)).isEqualTo("K09");
        assertThat(Continent.parse("k45")).isEqualTo(45);
        assertThat(Continent.parse("7")).isEqualTo(7);
        assertThat(Continent.parse("K100")).isNull();
        assertThat(Continent.minX(45)).isEqualTo(500);
        assertThat(Continent.minY(45)).isEqualTo(400);
    }

    @Test
    void rankingByContinentAndTheTribeThatHoldsIt() throws Exception {
        Player ana = newPlayer("conta");
        Player bia = newPlayer("contb");
        Player cid = newPlayer("contc");
        String tribeA = tribe(ana, "A");
        String tribeC = tribe(cid, "C");
        // All three in K09: Ana (tribe A) biggest, Bia without tribe, Cid (tribe C) smallest.
        move(ana, 905, 15, 900);
        move(bia, 950, 40, 700);
        move(cid, 990, 90, 300);

        String ranking = "/api/v1/game/worlds/" + ana.worldId() + "/ranking";
        JsonNode k09 = json(perform(get(ranking).param("continent", "K09"), ana).andExpect(status().isOk()));
        assertThat(k09.get("continent").asText()).isEqualTo("K09");
        assertThat(k09.get("continents").toString()).contains("K09");
        assertThat(k09.get("players").size()).isEqualTo(3);
        assertThat(k09.get("players").get(0).get("name").asText()).isEqualTo(ana.name());
        assertThat(k09.get("players").get(0).get("points").asLong()).isEqualTo(900);
        assertThat(k09.get("players").get(1).get("name").asText()).isEqualTo(bia.name());
        assertThat(k09.get("tribes").size()).isEqualTo(2);
        assertThat(k09.get("tribes").get(0).get("tribeId").asText()).isEqualTo(tribeA);
        assertThat(k09.get("tribes").get(0).get("points").asLong()).isEqualTo(900);

        JsonNode world = json(perform(get(ranking), ana).andExpect(status().isOk()));
        assertThat(world.get("continent").isNull()).isTrue();
        assertThat(world.get("players").size()).isGreaterThanOrEqualTo(3);

        perform(get(ranking).param("continent", "Z9"), ana).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONTINENT_INVALID"));

        JsonNode continents = json(perform(get("/api/v1/game/worlds/" + ana.worldId() + "/continents"), ana).andExpect(status().isOk()));
        assertThat(continents.get("size").asInt()).isEqualTo(100);
        assertThat(continents.get("myContinent").asText()).isEqualTo("K09");
        JsonNode mine = null;
        for (JsonNode c : continents.get("continents")) {
            if (c.get("label").asText().equals("K09")) {
                mine = c;
            }
        }
        assertThat(mine).isNotNull();
        assertThat(mine.get("minX").asInt()).isEqualTo(900);
        assertThat(mine.get("minY").asInt()).isEqualTo(0);
        assertThat(mine.get("players").asInt()).isEqualTo(3);
        assertThat(mine.get("points").asLong()).isEqualTo(1900);
        assertThat(mine.get("mine").asBoolean()).isTrue();
        assertThat(mine.get("myTribeShare").asText()).isEqualTo("47%");
        assertThat(mine.get("tribes").get(0).get("tribeId").asText()).isEqualTo(tribeA);
        assertThat(mine.get("tribes").get(0).get("percent").asInt()).isEqualTo(47);
        assertThat(mine.get("tribes").get(1).get("tribeId").asText()).isEqualTo(tribeC);
        assertThat(mine.get("topPlayer").get("name").asText()).isEqualTo(ana.name());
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
