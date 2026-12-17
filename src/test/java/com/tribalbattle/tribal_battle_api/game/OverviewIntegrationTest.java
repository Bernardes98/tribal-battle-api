package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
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
class OverviewIntegrationTest {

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
    void listsEveryOwnVillageWithTotalsQueuesAndIncomingAttacks() throws Exception {
        Player owner = newPlayer("lord");
        Player enemy = newPlayer("enemy");
        GameVillage first = village(owner);
        first.getUnits().put(UnitType.LANCER, 30);
        villageRepository.save(first);

        clock.advance(Duration.ofSeconds(1));
        int x = first.getX() + 3;
        while (villageRepository.existsByWorldIdAndXAndY(first.getWorldId(), x, first.getY())) {
            x++;
        }
        GameVillage second = GameVillage.builder()
                .worldId(first.getWorldId())
                .playerId(first.getPlayerId())
                .name("Second")
                .x(x)
                .y(first.getY())
                .build();
        VillageEngine.initialize(second, clock.instant());
        second.getUnits().put(UnitType.LANCER, 12);
        second.getUnits().put(UnitType.SCOUT, 4);
        villageRepository.save(second);

        perform(post("/api/v1/game/villages/" + owner.villageId() + "/build").contentType(MediaType.APPLICATION_JSON)
                .content("{\"building\":\"LUMBER_CAMP\"}"), owner)
                .andExpect(status().isOk());

        GameVillage attacker = village(enemy);
        attacker.getUnits().put(UnitType.RAIDER, 10);
        villageRepository.save(attacker);
        perform(post("/api/v1/game/villages/" + enemy.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + owner.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":10}}"), enemy)
                .andExpect(status().isCreated());

        JsonNode overview = json(perform(get("/api/v1/game/worlds/" + owner.worldId() + "/overview"), owner)
                .andExpect(status().isOk()));
        JsonNode villages = overview.get("villages");
        assertThat(villages.size()).isEqualTo(2);
        JsonNode home = villages.get(0);
        JsonNode other = villages.get(1);
        assertThat(home.get("id").asText()).isEqualTo(owner.villageId());
        assertThat(other.get("name").asText()).isEqualTo("Second");

        assertThat(home.get("units").get("LANCER").asInt()).isEqualTo(30);
        assertThat(other.get("units").get("SCOUT").asInt()).isEqualTo(4);
        assertThat(overview.get("totalUnits").get("LANCER").asInt()).isEqualTo(42);
        assertThat(overview.get("totalResources").get("wood").asLong())
                .isEqualTo(home.get("resources").get("wood").asLong() + other.get("resources").get("wood").asLong());

        assertThat(home.get("building").get("label").asText()).isEqualTo("Serraria");
        assertThat(home.get("building").get("items").asInt()).isEqualTo(1);
        assertThat(other.get("building").isNull()).isTrue();

        assertThat(home.get("incomingAttacks").asInt()).isEqualTo(1);
        assertThat(home.get("nextAttackAt").isNull()).isFalse();
        assertThat(other.get("incomingAttacks").asInt()).isZero();
        assertThat(overview.get("totalIncomingAttacks").asInt()).isEqualTo(1);

        JsonNode enemyView = json(perform(get("/api/v1/game/worlds/" + enemy.worldId() + "/overview"), enemy));
        assertThat(enemyView.get("villages").size()).isEqualTo(1);
        assertThat(enemyView.get("villages").get(0).get("movements").asInt()).isEqualTo(1);
        assertThat(enemyView.get("villages").get(0).get("incomingAttacks").asInt()).isZero();
    }

    // ------------------------------------------------------------- helpers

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
