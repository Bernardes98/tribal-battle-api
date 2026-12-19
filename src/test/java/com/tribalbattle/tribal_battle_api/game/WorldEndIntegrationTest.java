package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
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
@TestPropertySource(properties = {"app.game.domination.min-villages=3", "app.game.domination.hold=P7D"})
class WorldEndIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GameWorldRepository worldRepository;

    record Player(String token, String playerId, String villageId) {
    }

    @Test
    void aTribeHoldingTheDominationLongEnoughEndsTheWorld() throws Exception {
        GameWorld world = worldRepository.save(GameWorld.builder()
                .slug("fim-" + UUID.randomUUID().toString().substring(0, 8))
                .name("Mundo do Fim")
                .size(200)
                .speed(2.0)
                .unitSpeed(1.0)
                .build());
        String worldId = world.getId().toString();
        String domination = "/api/v1/game/worlds/" + worldId + "/domination";

        Player conqueror = join(worldId, "conqueror");
        Player rival = join(worldId, "rival");
        perform(post("/api/v1/game/worlds/" + worldId + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Lobos do Norte\",\"tag\":\"LOBO\"}"), conqueror)
                .andExpect(status().isCreated());

        // 1 of 2 villages: no leader yet.
        perform(get(domination), rival)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.playerVillages").value(2))
                .andExpect(jsonPath("$.tribes[0].tag").value("LOBO"))
                .andExpect(jsonPath("$.tribes[0].share").value(0.5))
                .andExpect(jsonPath("$.leader").isEmpty())
                .andExpect(jsonPath("$.targetShare").value(0.6))
                .andExpect(jsonPath("$.minVillages").value(3));

        // 3 of 4: the tribe dominates and the timer starts (7 days at speed 2 = 3.5 days).
        addVillages(world, conqueror, 2);
        JsonNode leading = json(perform(get(domination), rival));
        assertThat(leading.get("leader").get("tag").asText()).isEqualTo("LOBO");
        assertThat(leading.get("holdMillis").asLong()).isEqualTo(Duration.ofHours(84).toMillis());
        Instant endsAt = Instant.parse(leading.get("endsAt").asText());
        assertThat(endsAt).isEqualTo(Instant.parse(leading.get("leaderSince").asText()).plus(Duration.ofHours(84)));

        // Falling below the target resets the timer.
        addVillages(world, rival, 2);
        perform(get(domination), rival).andExpect(jsonPath("$.leader").isEmpty()).andExpect(jsonPath("$.endsAt").isEmpty());
        villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(UUID.fromString(rival.playerId())).stream()
                .filter(village -> !village.getId().toString().equals(rival.villageId()))
                .forEach(villageRepository::delete);
        clock.advance(Duration.ofHours(1));
        leading = json(perform(get(domination), rival));
        endsAt = Instant.parse(leading.get("endsAt").asText());
        assertThat(endsAt).isAfter(Instant.parse(leading.get("serverTime").asText()).plus(Duration.ofHours(83)));

        // Held long enough: the world ends.
        clock.advance(Duration.between(clock.instant(), endsAt).plusSeconds(1));
        perform(get(domination), rival)
                .andExpect(jsonPath("$.endedAt").value(endsAt.toString()))
                .andExpect(jsonPath("$.winner.tag").value("LOBO"))
                .andExpect(jsonPath("$.winner.members[0]").value("conqueror"));

        perform(post("/api/v1/game/villages/" + rival.villageId() + "/build").contentType(MediaType.APPLICATION_JSON)
                .content("{\"building\":\"WAREHOUSE\"}"), rival)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORLD_ENDED"));
        perform(get("/api/v1/game/villages/" + rival.villageId()), rival).andExpect(status().isOk());
        Player late = register("latecomer");
        perform(post("/api/v1/game/worlds/" + worldId + "/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"latecomer\"}"), late)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WORLD_ENDED"));

        // The hall of fame keeps the world as it was when it ended.
        JsonNode hall = json(perform(get("/api/v1/game/hall-of-fame"), late).andExpect(status().isOk()));
        JsonNode entry = null;
        for (JsonNode w : hall.get("worlds")) {
            if (w.get("worldId").asText().equals(worldId)) {
                entry = w;
            }
        }
        assertThat(entry).isNotNull();
        assertThat(entry.get("worldName").asText()).isEqualTo("Mundo do Fim");
        assertThat(entry.get("winner").get("tag").asText()).isEqualTo("LOBO");
        assertThat(entry.get("winner").get("members").toString()).contains("conqueror");
        assertThat(entry.get("winner").get("crest").get("shape").asText()).isEqualTo("BANNER");
        assertThat(entry.get("players").get(0).get("name").asText()).isEqualTo("conqueror");
        assertThat(entry.get("players").get(0).get("villages").asLong()).isEqualTo(3);
        assertThat(entry.get("tribes").get(0).get("tag").asText()).isEqualTo("LOBO");
        assertThat(entry.get("totals").get("players").asLong()).isEqualTo(2);
        assertThat(entry.get("totals").get("villages").asLong()).isEqualTo(4);
        assertThat(entry.get("endedAt").asText()).isEqualTo(endsAt.toString());

        // Later changes do not touch the snapshot.
        addVillages(world, rival, 3);
        JsonNode again = json(perform(get("/api/v1/game/hall-of-fame"), late));
        for (JsonNode w : again.get("worlds")) {
            if (w.get("worldId").asText().equals(worldId)) {
                assertThat(w.get("totals").get("villages").asLong()).isEqualTo(4);
            }
        }
        mockMvc.perform(get("/api/v1/game/hall-of-fame")).andExpect(status().isUnauthorized());
    }

    // ------------------------------------------------------------- helpers

    private void addVillages(GameWorld world, Player player, int count) {
        GameVillage home = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        for (int i = 1; i <= count; i++) {
            GameVillage village = GameVillage.builder()
                    .worldId(world.getId())
                    .playerId(UUID.fromString(player.playerId()))
                    .name("Extra " + i)
                    .x(home.getX() + 50 + i)
                    .y(home.getY())
                    .build();
            VillageEngine.initialize(village, clock.instant());
            villageRepository.save(village);
        }
    }

    private Player register(String name) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String token = objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + name + "\",\"email\":\"" + name + "-" + suffix + "@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
        return new Player(token, null, null);
    }

    private Player join(String worldId, String name) throws Exception {
        Player user = register(name);
        JsonNode player = json(perform(post("/api/v1/game/worlds/" + worldId + "/join")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + name + "\"}"), user).andExpect(status().isCreated()));
        return new Player(user.token(), player.get("id").asText(), player.get("villages").get(0).get("id").asText());
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, Player player) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + player.token()));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
