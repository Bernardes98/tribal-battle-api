package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameTransportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class BalanceIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GameTransportRepository transportRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void balancesResourcesBetweenOwnVillages() throws Exception {
        Player owner = newPlayer("equil");
        Player lone = newPlayer("sozinho");
        GameVillage first = villageRepository.findById(UUID.fromString(owner.villageId())).orElseThrow();
        first.getBuildings().put(BuildingType.MARKET, 10);
        first.getBuildings().put(BuildingType.WAREHOUSE, 20);
        first.setWood(6000.0);
        first.setStone(6000.0);
        first.setIron(0.0);
        first.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(first);

        clock.advance(Duration.ofSeconds(1));
        int x = first.getX() + 3;
        while (villageRepository.existsByWorldIdAndXAndY(first.getWorldId(), x, first.getY())) {
            x++;
        }
        GameVillage second = GameVillage.builder()
                .worldId(first.getWorldId())
                .playerId(first.getPlayerId())
                .name("Segunda")
                .x(x)
                .y(first.getY())
                .build();
        VillageEngine.initialize(second, clock.instant());
        second.getBuildings().put(BuildingType.WAREHOUSE, 20);
        second.setWood(0.0);
        second.setStone(0.0);
        second.setIron(0.0);
        villageRepository.save(second);

        String base = "/api/v1/game/worlds/" + owner.worldId() + "/market/balance";
        JsonNode plan = json(perform(get(base), owner).andExpect(status().isOk()));
        assertThat(plan.get("sent").asBoolean()).isFalse();
        assertThat(plan.get("villages")).hasSize(2);
        assertThat(plan.get("trips")).hasSize(1);
        JsonNode trip = plan.get("trips").get(0);
        assertThat(trip.get("from").get("id").asText()).isEqualTo(first.getId().toString());
        assertThat(trip.get("to").get("id").asText()).isEqualTo(second.getId().toString());
        assertThat(trip.get("wood").asLong()).isEqualTo(3000);
        assertThat(trip.get("stone").asLong()).isEqualTo(3000);
        assertThat(trip.get("iron").asLong()).isZero();
        assertThat(trip.get("merchants").asInt()).isEqualTo(6);
        assertThat(trip.get("travelMillis").asLong()).isPositive();
        assertThat(plan.get("villages").get(1).get("after").get("wood").asLong()).isEqualTo(3000);
        // A preview moves nothing.
        assertThat(villageRepository.findById(first.getId()).orElseThrow().getWood()).isCloseTo(6000.0, org.assertj.core.data.Offset.offset(1.0));

        perform(post(base), owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.sent").value(true))
                .andExpect(jsonPath("$.trips.length()").value(1));
        assertThat(villageRepository.findById(first.getId()).orElseThrow().getWood()).isCloseTo(3000.0, org.assertj.core.data.Offset.offset(1.0));
        assertThat(transportRepository.merchantsOut(first.getId())).isEqualTo(6);

        // What is on its way counts: nothing left to even out.
        perform(get(base), owner).andExpect(jsonPath("$.trips").isEmpty())
                .andExpect(jsonPath("$.villages[1].before.wood").value(3000));
        perform(post(base), owner).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BALANCE_NOTHING"));

        // A single village has nothing to balance.
        String loneBase = "/api/v1/game/worlds/" + lone.worldId() + "/market/balance";
        perform(get(loneBase), lone).andExpect(status().isOk()).andExpect(jsonPath("$.trips").isEmpty());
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
