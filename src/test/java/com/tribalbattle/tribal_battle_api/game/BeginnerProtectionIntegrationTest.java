package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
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
@TestPropertySource(properties = "app.game.beginner-protection=P3D")
class BeginnerProtectionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GamePlayerRepository playerRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void newPlayersCannotBeAttackedUntilTheyAttackAPlayer() throws Exception {
        Player veteran = newPlayer("veteran");
        Player rookie = newPlayer("rookie");
        for (Player player : new Player[]{veteran, rookie}) {
            GameVillage village = village(player);
            village.getUnits().put(UnitType.RAIDER, 20);
            villageRepository.save(village);
        }

        JsonNode rookieVillage = json(perform(get("/api/v1/game/villages/" + rookie.villageId()), rookie));
        Instant until = Instant.parse(rookieVillage.get("protectedUntil").asText());
        assertThat(until).isAfter(clock.instant());

        // The veteran's protection is over.
        var veteranPlayer = playerRepository.findById(UUID.fromString(veteran.playerId())).orElseThrow();
        veteranPlayer.setProtectedUntil(null);
        playerRepository.save(veteranPlayer);
        perform(get("/api/v1/game/villages/" + veteran.villageId()), veteran)
                .andExpect(jsonPath("$.protectedUntil").isEmpty());

        GameVillage rookieHome = village(rookie);
        JsonNode map = json(perform(get("/api/v1/game/worlds/" + veteran.worldId() + "/map")
                .param("x", rookieHome.getX().toString()).param("y", rookieHome.getY().toString()).param("radius", "1"), veteran));
        boolean shown = false;
        for (JsonNode village : map.get("villages")) {
            if (village.get("id").asText().equals(rookie.villageId())) {
                assertThat(village.get("protectedUntil").asText()).isEqualTo(rookieVillage.get("protectedUntil").asText());
                shown = true;
            }
        }
        assertThat(shown).isTrue();

        perform(post("/api/v1/game/villages/" + veteran.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content(attack(rookie.villageId())), veteran)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TARGET_PROTECTED"));
        // Support is still allowed.
        perform(post("/api/v1/game/villages/" + veteran.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content(attack(rookie.villageId()).replace("ATTACK", "SUPPORT")), veteran)
                .andExpect(status().isCreated());

        // Attacking a player ends the rookie's protection for good.
        perform(post("/api/v1/game/villages/" + rookie.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content(attack(veteran.villageId())), rookie)
                .andExpect(status().isCreated());
        perform(get("/api/v1/game/villages/" + rookie.villageId()), rookie)
                .andExpect(jsonPath("$.protectedUntil").isEmpty());
        perform(post("/api/v1/game/villages/" + veteran.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content(attack(rookie.villageId()).replace("\"RAIDER\":5", "\"RAIDER\":3")), veteran)
                .andExpect(status().isCreated());
    }

    @Test
    void protectionRunsOutByItself() throws Exception {
        Player rookie = newPlayer("sleeper");
        JsonNode village = json(perform(get("/api/v1/game/villages/" + rookie.villageId()), rookie));
        Instant until = Instant.parse(village.get("protectedUntil").asText());
        clock.advance(Duration.between(clock.instant(), until).plusSeconds(1));
        perform(get("/api/v1/game/villages/" + rookie.villageId()), rookie)
                .andExpect(jsonPath("$.protectedUntil").isEmpty());
    }

    private static String attack(String targetId) {
        return "{\"targetVillageId\":\"" + targetId + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":5}}";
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
