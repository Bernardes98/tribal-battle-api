package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Metric;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Mission;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Period;
import com.tribalbattle.tribal_battle_api.game.service.MissionTracker;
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
class MissionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private MissionTracker tracker;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void finishedMissionsPayOnceIntoTheChosenVillage() throws Exception {
        Player player = newPlayer("missao");
        Player other = newPlayer("outro");
        String base = "/api/v1/game/worlds/" + player.worldId() + "/missions";
        Instant now = clock.instant();
        Mission mission = Missions.of(Period.DAY, Period.DAY.start(now)).get(0);

        JsonNode state = json(perform(get(base), player).andExpect(status().isOk()));
        assertThat(state.get("day").get("missions")).hasSize(3);
        assertThat(state.get("week").get("missions")).hasSize(3);
        assertThat(state.get("day").get("missions").get(0).get("metric").asText()).isEqualTo(mission.metric().name());
        assertThat(state.get("claimable").asInt()).isZero();

        // Not done yet
        UUID playerId = UUID.fromString(player.playerId());
        tracker.add(playerId, mission.metric(), mission.target() - 1, now);
        perform(claim(base, "DAY", mission.metric().name(), player.villageId()), player)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MISSION_NOT_DONE"));

        tracker.add(playerId, mission.metric(), 5, now);
        state = json(perform(get(base), player));
        JsonNode first = state.get("day").get("missions").get(0);
        assertThat(first.get("progress").asLong()).isEqualTo(mission.target());
        assertThat(first.get("completed").asBoolean()).isTrue();
        assertThat(state.get("claimable").asInt()).isGreaterThanOrEqualTo(1);

        // Somebody else's village cannot take the reward.
        perform(claim(base, "DAY", mission.metric().name(), other.villageId()), player).andExpect(status().isNotFound());

        GameVillage village = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        village.setWood(0.0);
        village.setStone(0.0);
        village.setIron(0.0);
        villageRepository.save(village);
        JsonNode claimed = json(perform(claim(base, "DAY", mission.metric().name(), player.villageId()), player)
                .andExpect(status().isOk()));
        assertThat(claimed.get("day").get("missions").get(0).get("claimed").asBoolean()).isTrue();
        GameVillage paid = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        assertThat(Math.round(paid.getWood())).isEqualTo(mission.reward().wood());
        assertThat(Math.round(paid.getIron())).isEqualTo(mission.reward().iron());
        perform(claim(base, "DAY", mission.metric().name(), player.villageId()), player)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MISSION_ALREADY_CLAIMED"));

        // A metric that is not on offer today, and garbage
        Metric missing = null;
        for (Metric metric : Metric.values()) {
            if (Missions.find(Period.DAY, Period.DAY.start(now), metric) == null) {
                missing = metric;
            }
        }
        perform(claim(base, "DAY", missing.name(), player.villageId()), player)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MISSION_NOT_FOUND"));
        perform(claim(base, "MONTH", "BUILD", player.villageId()), player)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MISSION_INVALID"));

        // The next day brings fresh missions.
        clock.advance(Duration.ofDays(1));
        state = json(perform(get(base), player));
        for (JsonNode m : state.get("day").get("missions")) {
            assertThat(m.get("progress").asLong()).isZero();
            assertThat(m.get("claimed").asBoolean()).isFalse();
        }
    }

    @Test
    void buildingAndRecruitingCount() throws Exception {
        Player player = newPlayer("conta");
        String base = "/api/v1/game/worlds/" + player.worldId() + "/missions";
        GameVillage village = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        village.setWood(5000.0);
        village.setStone(5000.0);
        village.setIron(5000.0);
        village.getBuildings().put(BuildingType.BARRACKS, 1);
        villageRepository.save(village);

        perform(post("/api/v1/game/villages/" + player.villageId() + "/build")
                .contentType(MediaType.APPLICATION_JSON).content("{\"building\":\"HALL\"}"), player)
                .andExpect(status().isOk());
        perform(post("/api/v1/game/villages/" + player.villageId() + "/recruit")
                .contentType(MediaType.APPLICATION_JSON).content("{\"unit\":\"LANCER\",\"amount\":4}"), player)
                .andExpect(status().isOk());

        JsonNode state = json(perform(get(base), player));
        for (String period : new String[]{"day", "week"}) {
            for (JsonNode m : state.get(period).get("missions")) {
                long expected = switch (m.get("metric").asText()) {
                    case "BUILD" -> 1;
                    case "RECRUIT" -> 4;
                    default -> 0;
                };
                assertThat(m.get("progress").asLong()).as(period + " " + m.get("metric").asText()).isEqualTo(expected);
            }
        }
    }

    private MockHttpServletRequestBuilder claim(String base, String period, String metric, String villageId) {
        return post(base + "/claim").contentType(MediaType.APPLICATION_JSON)
                .content("{\"period\":\"" + period + "\",\"metric\":\"" + metric + "\",\"villageId\":\"" + villageId + "\"}");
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
