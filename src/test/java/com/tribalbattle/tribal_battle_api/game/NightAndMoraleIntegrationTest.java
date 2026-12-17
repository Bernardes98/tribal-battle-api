package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.CommandProcessor;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
import java.time.ZonedDateTime;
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
class NightAndMoraleIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private CommandProcessor commandProcessor;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void configExposesTheNightRules() throws Exception {
        mockMvc.perform(get("/api/v1/game/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.night.zone").value("America/Sao_Paulo"))
                .andExpect(jsonPath("$.night.startHour").value(0))
                .andExpect(jsonPath("$.night.endHour").value(8))
                .andExpect(jsonPath("$.night.defenseFactor").value(2.0))
                .andExpect(jsonPath("$.night.minMorale").value(0.3));
    }

    @Test
    void bigPlayersAttackSmallOnesWithLowMoraleAndNightDoublesDefense() throws Exception {
        Player big = newPlayer("giant");
        Player small = newPlayer("sprout");
        GameVillage attacker = village(big);
        for (BuildingType building : new BuildingType[]{BuildingType.HALL, BuildingType.LUMBER_CAMP, BuildingType.QUARRY,
                BuildingType.IRON_MINE, BuildingType.WAREHOUSE, BuildingType.HOMESTEAD}) {
            attacker.getBuildings().put(building, 30);
        }
        attacker.getUnits().put(UnitType.RAIDER, 50);
        VillageEngine.refreshPoints(attacker);
        villageRepository.save(attacker);
        long bigPoints = attacker.getPoints();
        GameVillage defender = village(small);
        long smallPoints = defender.getPoints();
        String commands = "/api/v1/game/villages/" + big.villageId() + "/commands";
        String units = "{\"targetVillageId\":\"" + small.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":50}}";

        // Morale against the small player, full morale against barbarians.
        JsonNode preview = json(perform(post(commands + "/preview").param("targetVillageId", small.villageId()).contentType(MediaType.APPLICATION_JSON).content("{\"RAIDER\":50}"), big)
                .andExpect(status().isOk()));
        double expected = NightAndMorale.morale(bigPoints, smallPoints, false);
        assertThat(expected).isLessThan(1.0);
        assertThat(preview.get("morale").asDouble()).isEqualTo(expected);
        long travel = preview.get("travelMillis").asLong();

        // Move the clock so the troops land at 2 o'clock in the morning, Brasília time.
        ZonedDateTime now = clock.instant().atZone(NightAndMorale.ZONE);
        Instant landing = now.toLocalDate().plusDays(1).atTime(2, 0).atZone(NightAndMorale.ZONE).toInstant();
        clock.advance(Duration.between(clock.instant(), landing.minusMillis(travel)));
        preview = json(perform(post(commands + "/preview").param("targetVillageId", small.villageId()).contentType(MediaType.APPLICATION_JSON).content("{\"RAIDER\":50}"), big));
        assertThat(preview.get("nightArrival").asBoolean()).isTrue();

        commandProcessor.setLuck(() -> 0);
        try {
            perform(post(commands).contentType(MediaType.APPLICATION_JSON).content(units), big)
                    .andExpect(status().isCreated());
            clock.advance(Duration.ofMillis(travel).plusSeconds(1));
            JsonNode reports = json(perform(get("/api/v1/game/worlds/" + big.worldId() + "/reports"), big));
            JsonNode payload = json(perform(get("/api/v1/game/reports/" + reports.get("reports").get(0).get("id").asText()), big))
                    .get("payload");
            assertThat(payload.get("night").asBoolean()).isTrue();
            // Morale uses the points both players have when the troops arrive.
            double atArrival = NightAndMorale.morale(village(big).getPoints(), village(small).getPoints(), false);
            assertThat(payload.get("morale").asDouble()).isEqualTo(atArrival).isLessThan(1.0);

            JsonNode defense = json(perform(get("/api/v1/game/worlds/" + small.worldId() + "/reports"), small));
            JsonNode defensePayload = json(perform(get("/api/v1/game/reports/" + defense.get("reports").get(0).get("id").asText()), small))
                    .get("payload");
            assertThat(defensePayload.get("night").asBoolean()).isTrue();
        } finally {
            commandProcessor.setLuck(() -> java.util.concurrent.ThreadLocalRandom.current()
                    .nextDouble(-com.tribalbattle.tribal_battle_api.game.rules.CombatResolver.MAX_LUCK,
                            com.tribalbattle.tribal_battle_api.game.rules.CombatResolver.MAX_LUCK));
        }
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
