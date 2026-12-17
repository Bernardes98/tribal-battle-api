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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class WatchtowerIntegrationTest {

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
    void theWatchtowerSpotsTheSlowestUnitOfAnIncomingAttack() throws Exception {
        Player attacker = newPlayer("raider");
        Player defender = newPlayer("lookout");
        GameVillage origin = village(attacker);
        origin.getUnits().put(UnitType.LANCER, 50);
        origin.getUnits().put(UnitType.RAM, 2);
        villageRepository.save(origin);

        perform(post("/api/v1/game/villages/" + attacker.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + defender.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"LANCER\":50,\"RAM\":2}}"), attacker)
                .andExpect(status().isCreated());

        String movements = "/api/v1/game/villages/" + defender.villageId() + "/movements";
        JsonNode blind = json(perform(get(movements), defender)).get("commands").get(0);
        assertThat(blind.get("direction").asText()).isEqualTo("INCOMING");
        assertThat(blind.get("units").isNull()).isTrue();
        assertThat(blind.get("spottedAt").isNull()).isTrue();
        assertThat(blind.get("slowestUnit").isNull()).isTrue();

        GameVillage target = village(defender);
        target.getBuildings().put(BuildingType.WATCHTOWER, 1);
        villageRepository.save(target);
        JsonNode watched = json(perform(get(movements), defender)).get("commands").get(0);
        Instant sentAt = Instant.parse(watched.get("sentAt").asText());
        Instant arrivesAt = Instant.parse(watched.get("arrivesAt").asText());
        Instant spottedAt = Instant.parse(watched.get("spottedAt").asText());
        assertThat(spottedAt).isBetween(sentAt, arrivesAt);
        if (spottedAt.isAfter(clock.instant())) {
            assertThat(watched.get("slowestUnit").isNull()).isTrue();
            clock.advance(Duration.between(clock.instant(), spottedAt).plusSeconds(1));
        }
        JsonNode spotted = json(perform(get(movements), defender)).get("commands").get(0);
        assertThat(spotted.get("slowestUnit").asText()).isEqualTo("RAM");
        assertThat(spotted.get("units").isNull()).isTrue();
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
