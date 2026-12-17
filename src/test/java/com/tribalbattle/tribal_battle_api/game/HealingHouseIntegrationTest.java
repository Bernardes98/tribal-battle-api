package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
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
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class HealingHouseIntegrationTest {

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
    void fallenAttackersComeBackFromTheHealingHouse() throws Exception {
        Player player = newPlayer("healer");
        String base = "/api/v1/game/villages/" + player.villageId();
        GameVillage self = village(player);
        self.getUnits().put(UnitType.LANCER, 1000);
        self.getBuildings().put(BuildingType.HOSPITAL, 1);
        self.getBuildings().put(BuildingType.HOMESTEAD, 30);
        villageRepository.save(self);

        String barbarianId = nearestBarbarian(player, self);
        GameVillage barbarian = villageRepository.findById(UUID.fromString(barbarianId)).orElseThrow();
        barbarian.getUnits().put(UnitType.LANCER, 50_000);
        villageRepository.save(barbarian);

        perform(post(base + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + barbarianId + "\",\"type\":\"ATTACK\",\"units\":{\"LANCER\":1000}}"), player)
                .andExpect(status().isCreated());
        JsonNode movements = json(perform(get(base + "/movements"), player));
        Instant arrives = Instant.parse(movements.get("commands").get(0).get("arrivesAt").asText());
        clock.advance(Duration.between(clock.instant(), arrives).plusSeconds(1));

        JsonNode reports = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/reports"), player));
        JsonNode payload = json(perform(get("/api/v1/game/reports/" + reports.get("reports").get(0).get("id").asText()), player))
                .get("payload");
        assertThat(payload.get("attackerWon").asBoolean()).isFalse();
        // A fifth of 1000 would be 200, but level 1 has 150 beds.
        assertThat(payload.get("attackerWounded").get("LANCER").asInt()).isEqualTo(150);

        JsonNode village = json(perform(get(base), player));
        assertThat(village.get("hospital").get("beds").asInt()).isEqualTo(150);
        assertThat(village.get("hospital").get("used").asInt()).isEqualTo(150);
        JsonNode group = village.get("hospital").get("wounded").get(0);
        assertThat(group.get("unit").asText()).isEqualTo("LANCER");
        assertThat(group.get("amount").asInt()).isEqualTo(150);
        assertThat(unitAmount(village, "LANCER")).isZero();

        clock.advance(Duration.between(clock.instant(), Instant.parse(group.get("healsAt").asText())).plusSeconds(1));
        JsonNode healed = json(perform(get(base), player));
        assertThat(healed.get("hospital").get("wounded").size()).isZero();
        assertThat(unitAmount(healed, "LANCER")).isEqualTo(150);
    }

    private static int unitAmount(JsonNode village, String unit) {
        for (JsonNode stock : village.get("units")) {
            if (stock.get("type").asText().equals(unit)) {
                return stock.get("amount").asInt();
            }
        }
        return 0;
    }

    // ------------------------------------------------------------- helpers

    private String nearestBarbarian(Player player, GameVillage self) throws Exception {
        JsonNode map = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/map")
                .param("x", self.getX().toString()).param("y", self.getY().toString()).param("radius", "10"), player));
        String barbarianId = null;
        double nearest = Double.MAX_VALUE;
        for (JsonNode village : map.get("villages")) {
            double distance = Math.hypot(village.get("x").asInt() - self.getX(), village.get("y").asInt() - self.getY());
            if (village.get("owner").asText().equals("BARBARIAN") && distance < nearest) {
                barbarianId = village.get("id").asText();
                nearest = distance;
            }
        }
        assertThat(barbarianId).isNotNull();
        return barbarianId;
    }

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
