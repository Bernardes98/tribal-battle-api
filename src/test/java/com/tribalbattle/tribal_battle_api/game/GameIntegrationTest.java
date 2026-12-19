package com.tribalbattle.tribal_battle_api.game;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class GameIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MutableClock clock;

    @Test
    void playerJoinsBuildsAndRecruits() throws Exception {
        String token = register("builder");

        JsonNode worlds = json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String worldId = worlds.get(0).get("id").asText();
        assertThat(worlds.get(0).get("joined").asBoolean()).isFalse();

        JsonNode player = json(mockMvc.perform(post("/api/v1/game/worlds/" + worldId + "/join")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Chefe " + suffix() + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String villageId = player.get("villages").get(0).get("id").asText();

        mockMvc.perform(post("/api/v1/game/worlds/" + worldId + "/join")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORLD_ALREADY_JOINED"));

        mockMvc.perform(get("/api/v1/game/villages/" + villageId).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resources.wood").value(500))
                .andExpect(jsonPath("$.buildings[0].type").value("HALL"))
                .andExpect(jsonPath("$.buildings[0].effects[0].key").value("BUILD_TIME"))
                .andExpect(jsonPath("$.buildings[0].effects[0].current").value(95.5))
                .andExpect(jsonPath("$.buildings[5].effects[0].key").value("POPULATION"))
                .andExpect(jsonPath("$.buildings[5].effects[0].current").value(220))
                .andExpect(jsonPath("$.population.troops").value(0))
                .andExpect(jsonPath("$.population.wounded").value(0))
                .andExpect(jsonPath("$.population.buildings").value(org.hamcrest.Matchers.greaterThan(0)));

        JsonNode afterBuild = json(mockMvc.perform(post("/api/v1/game/villages/" + villageId + "/build")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"building\":\"HALL\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buildQueue.length()").value(1))
                .andReturn().getResponse().getContentAsString());
        String orderId = afterBuild.get("buildQueue").get(0).get("id").asText();

        mockMvc.perform(delete("/api/v1/game/villages/" + villageId + "/build/" + orderId)
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buildQueue.length()").value(0))
                .andExpect(jsonPath("$.resources.wood").value(500));

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/v1/game/villages/" + villageId + "/build")
                            .header(HttpHeaders.AUTHORIZATION, bearer(token))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"building\":\"HALL\"}"))
                    .andExpect(status().isOk());
        }

        clock.advance(Duration.ofHours(2));

        mockMvc.perform(get("/api/v1/game/villages/" + villageId).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buildings[0].level").value(3))
                .andExpect(jsonPath("$.buildQueue.length()").value(0));

        mockMvc.perform(post("/api/v1/game/villages/" + villageId + "/build")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"building\":\"BARRACKS\"}"))
                .andExpect(status().isOk());

        clock.advance(Duration.ofHours(1));

        mockMvc.perform(post("/api/v1/game/villages/" + villageId + "/recruit")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"unit\":\"LANCER\",\"amount\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recruitQueue[0].amount").value(2));

        clock.advance(Duration.ofHours(1));

        mockMvc.perform(get("/api/v1/game/villages/" + villageId).header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.units[0].type").value("LANCER"))
                .andExpect(jsonPath("$.units[0].amount").value(2))
                .andExpect(jsonPath("$.recruitQueue.length()").value(0));
    }

    @Test
    void villagesArePrivateToTheirOwner() throws Exception {
        String owner = register("owner");
        String intruder = register("intruder");

        JsonNode worlds = json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andReturn().getResponse().getContentAsString());
        String worldId = worlds.get(0).get("id").asText();
        JsonNode player = json(mockMvc.perform(post("/api/v1/game/worlds/" + worldId + "/join")
                        .header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        String villageId = player.get("villages").get(0).get("id").asText();

        mockMvc.perform(get("/api/v1/game/villages/" + villageId).header(HttpHeaders.AUTHORIZATION, bearer(intruder)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("VILLAGE_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/game/villages/" + villageId))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void buildingWithoutRequirementsIsRejected() throws Exception {
        String token = register("rules");
        JsonNode worlds = json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andReturn().getResponse().getContentAsString());
        JsonNode player = json(mockMvc.perform(post("/api/v1/game/worlds/" + worlds.get(0).get("id").asText() + "/join")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andReturn().getResponse().getContentAsString());
        String villageId = player.get("villages").get(0).get("id").asText();

        mockMvc.perform(post("/api/v1/game/villages/" + villageId + "/build")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"building\":\"STABLE\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUILD_REQUIREMENTS"));

        mockMvc.perform(post("/api/v1/game/villages/" + villageId + "/build")
                        .header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"building\":\"CASTLE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("UNKNOWN_BUILDING"));
    }

    @Test
    void configListsBuildingsAndUnits() throws Exception {
        mockMvc.perform(get("/api/v1/game/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buildings.length()").value(17))
                .andExpect(jsonPath("$.units.length()").value(11));
    }

    @Test
    void encyclopediaHasEveryLevelUnitAndRule() throws Exception {
        mockMvc.perform(get("/api/v1/game/encyclopedia"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.buildings.length()").value(17))
                .andExpect(jsonPath("$.buildings[0].type").value("HALL"))
                .andExpect(jsonPath("$.buildings[0].levels.length()").value(20))
                .andExpect(jsonPath("$.buildings[0].levels[0].cost.wood").isNumber())
                .andExpect(jsonPath("$.units.length()").value(11))
                .andExpect(jsonPath("$.units[?(@.type=='SWORDSMAN')].research").value("UNIT_SWORDSMAN"))
                .andExpect(jsonPath("$.research.length()").value(org.hamcrest.Matchers.greaterThan(5)))
                .andExpect(jsonPath("$.combat.maxLuck").value(0.15))
                .andExpect(jsonPath("$.combat.nightDefense").value(2.0));
    }

    private String register(String prefix) throws Exception {
        String body = """
                {"displayName":"%s","email":"%s@example.com","password":"password123"}
                """.formatted(prefix, prefix + "-" + suffix());
        String response = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json(response).get("token").asText();
    }

    private JsonNode json(String content) {
        return objectMapper.readTree(content);
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @TestConfiguration
    static class ClockConfig {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        }
    }

    static class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
