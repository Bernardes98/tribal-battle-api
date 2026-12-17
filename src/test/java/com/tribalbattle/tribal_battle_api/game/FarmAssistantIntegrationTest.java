package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class FarmAssistantIntegrationTest {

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
    void savesTemplatesAndRaidsBarbariansWithOneClick() throws Exception {
        Player player = newPlayer("farmer");
        Player neighbour = newPlayer("neighbour");
        String base = "/api/v1/game/villages/" + player.villageId();
        GameVillage self = village(player);
        self.getUnits().put(UnitType.RAIDER, 100);
        villageRepository.save(self);

        JsonNode farm = json(perform(get(base + "/farm"), player));
        assertThat(farm.get("templates").size()).isEqualTo(2);
        assertThat(farm.get("templates").get(0).get("units").size()).isZero();
        assertThat(farm.get("unitsHome").get("RAIDER").asInt()).isEqualTo(100);
        JsonNode first = farm.get("targets").get(0);
        assertThat(first.get("outcome").isNull()).isTrue();
        assertThat(first.get("travelMillisA").isNull()).isTrue();
        double previous = 0;
        for (JsonNode target : farm.get("targets")) {
            assertThat(target.get("distance").asDouble()).isGreaterThanOrEqualTo(previous);
            previous = target.get("distance").asDouble();
        }
        String targetId = first.get("villageId").asText();
        GameVillage barbarian = villageRepository.findById(UUID.fromString(targetId)).orElseThrow();
        barbarian.getUnits().clear();
        villageRepository.save(barbarian);

        perform(put(base + "/farm/templates/A").contentType(MediaType.APPLICATION_JSON).content("{\"HERO\":1}"), player)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FARM_UNIT_NOT_ALLOWED"));
        farm = json(perform(put(base + "/farm/templates/A").contentType(MediaType.APPLICATION_JSON)
                .content("{\"RAIDER\":20}"), player).andExpect(status().isOk()));
        assertThat(farm.get("templates").get(0).get("units").get("RAIDER").asInt()).isEqualTo(20);
        assertThat(farm.get("templates").get(0).get("carry").asLong()).isEqualTo(20L * UnitType.RAIDER.carry());
        assertThat(farm.get("targets").get(0).get("travelMillisA").asLong()).isPositive();

        perform(post(base + "/farm/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + targetId + "\",\"slot\":\"B\"}"), player)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FARM_TEMPLATE_EMPTY"));
        perform(post(base + "/farm/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + neighbour.villageId() + "\",\"slot\":\"A\"}"), player)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FARM_NOT_BARBARIAN"));
        perform(post(base + "/farm/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + targetId + "\",\"slot\":\"a\"}"), player)
                .andExpect(status().isCreated());

        farm = json(perform(get(base + "/farm"), player));
        assertThat(farm.get("unitsHome").get("RAIDER").asInt()).isEqualTo(80);
        assertThat(farm.get("targets").get(0).get("attacksOnTheWay").asInt()).isEqualTo(1);

        clock.advance(Duration.ofMillis(farm.get("targets").get(0).get("travelMillisA").asLong()).plusSeconds(1));
        farm = json(perform(get(base + "/farm"), player));
        JsonNode raided = farm.get("targets").get(0);
        assertThat(raided.get("outcome").asText()).isEqualTo("CLEAN");
        assertThat(raided.get("capacity").asLong()).isGreaterThanOrEqualTo(20L * UnitType.RAIDER.carry());
        assertThat(raided.get("loot").asLong()).isPositive();
        assertThat(raided.get("attacksOnTheWay").asInt()).isZero();

        // A strong garrison turns the next raid into a defeat.
        barbarian = villageRepository.findById(UUID.fromString(targetId)).orElseThrow();
        barbarian.getUnits().put(UnitType.LANCER, 50_000);
        villageRepository.save(barbarian);
        perform(post(base + "/farm/send").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + targetId + "\",\"slot\":\"A\"}"), player)
                .andExpect(status().isCreated());
        clock.advance(Duration.ofMillis(raided.get("travelMillisA").asLong()).plusSeconds(1));
        farm = json(perform(get(base + "/farm"), player));
        assertThat(farm.get("targets").get(0).get("outcome").asText()).isEqualTo("DEFEAT");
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
