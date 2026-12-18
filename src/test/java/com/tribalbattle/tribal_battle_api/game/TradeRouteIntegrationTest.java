package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameTransport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameTransportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.service.TradeRouteRunner;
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
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class TradeRouteIntegrationTest {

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

    @Autowired
    private TradeRouteRunner runner;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void routesShipOnScheduleAndKeepTheReserve() throws Exception {
        Player owner = newPlayer("rota");
        Player stranger = newPlayer("estranho");
        GameVillage first = villageRepository.findById(UUID.fromString(owner.villageId())).orElseThrow();
        first.getBuildings().put(BuildingType.MARKET, 10);
        first.getBuildings().put(BuildingType.WAREHOUSE, 20);
        first.setWood(5000.0);
        first.setStone(5000.0);
        first.setIron(5000.0);
        first.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(first);
        int x = first.getX() + 3;
        while (villageRepository.existsByWorldIdAndXAndY(first.getWorldId(), x, first.getY())) {
            x++;
        }
        GameVillage second = GameVillage.builder()
                .worldId(first.getWorldId()).playerId(first.getPlayerId()).name("Segunda").x(x).y(first.getY()).build();
        VillageEngine.initialize(second, clock.instant());
        second = villageRepository.save(second);
        String base = "/api/v1/game/worlds/" + owner.worldId() + "/trade-routes";

        perform(post(base).contentType(MediaType.APPLICATION_JSON).content(body(first.getId(), first.getId(), 1000, 0, 60, null)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ROUTE_VILLAGES"));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content(body(first.getId(), second.getId(), 1000, 0, 30, null)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ROUTE_INTERVAL"));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content(body(first.getId(), second.getId(), 0, 0, 60, null)), owner)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ROUTE_AMOUNT"));
        perform(post(base).contentType(MediaType.APPLICATION_JSON)
                        .content(body(first.getId(), UUID.fromString(stranger.villageId()), 1000, 0, 60, null)), owner)
                .andExpect(status().isNotFound());

        // 1.500 wood per run every 2 h, keeping 4.000 at home
        JsonNode created = json(perform(post(base).contentType(MediaType.APPLICATION_JSON)
                .content(body(first.getId(), second.getId(), 1500, 4000, 120, null)), owner).andExpect(status().isOk()));
        assertThat(created.get("routes")).hasSize(1);
        JsonNode route = created.get("routes").get(0);
        assertThat(route.get("origin").get("id").asText()).isEqualTo(first.getId().toString());
        assertThat(route.get("lastStatus").isNull()).isTrue();
        String routeId = route.get("id").asText();

        Instant now = clock.instant();
        runner.run(now);
        List<GameTransport> sent = transportRepository.findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(first.getId(), first.getId());
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).getWood()).isEqualTo(1000);
        assertThat(sent.get(0).getTargetVillageId()).isEqualTo(second.getId());
        assertThat(villageRepository.findById(first.getId()).orElseThrow().getWood()).isCloseTo(4000.0, org.assertj.core.data.Offset.offset(5.0));
        route = json(perform(get(base), owner)).get("routes").get(0);
        assertThat(route.get("lastStatus").asText()).isEqualTo("SENT");
        assertThat(route.get("lastSent").asLong()).isEqualTo(1000);
        assertThat(Instant.parse(route.get("nextRunAt").asText())).isEqualTo(now.plus(Duration.ofHours(2)));

        // Not due yet: nothing more leaves.
        runner.run(now.plusSeconds(60));
        assertThat(transportRepository.findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(first.getId(), first.getId())).hasSize(1);

        // Paused routes do not run; switching back on runs at once, and the reserve holds.
        perform(put(base + "/" + routeId).contentType(MediaType.APPLICATION_JSON)
                .content(body(first.getId(), second.getId(), 1500, 4000, 120, false)), owner)
                .andExpect(status().isOk()).andExpect(jsonPath("$.routes[0].active").value(false));
        clock.advance(Duration.ofHours(3));
        runner.run(clock.instant());
        GameVillage reloaded = villageRepository.findById(first.getId()).orElseThrow();
        reloaded.setWood(3000.0);
        reloaded.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(reloaded);
        perform(put(base + "/" + routeId).contentType(MediaType.APPLICATION_JSON)
                .content(body(first.getId(), second.getId(), 1500, 4000, 120, true)), owner)
                .andExpect(status().isOk());
        runner.run(clock.instant());
        route = json(perform(get(base), owner)).get("routes").get(0);
        assertThat(route.get("lastStatus").asText()).isEqualTo("NO_RESOURCES");
        assertThat(Instant.parse(route.get("nextRunAt").asText())).isEqualTo(clock.instant().plus(Duration.ofMinutes(15)));

        // Strangers cannot touch it; the owner deletes it.
        perform(delete(base + "/" + routeId), stranger).andExpect(status().isNotFound());
        perform(delete(base + "/" + routeId), owner).andExpect(status().isOk()).andExpect(jsonPath("$.routes").isEmpty());
    }

    private static String body(UUID origin, UUID target, long wood, long keepWood, int interval, Boolean active) {
        return "{\"originVillageId\":\"" + origin + "\",\"targetVillageId\":\"" + target + "\","
                + "\"send\":{\"wood\":" + wood + ",\"stone\":0,\"iron\":0},"
                + "\"keep\":{\"wood\":" + keepWood + ",\"stone\":0,\"iron\":0},"
                + "\"intervalMinutes\":" + interval + (active == null ? "" : ",\"active\":" + active) + "}";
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
