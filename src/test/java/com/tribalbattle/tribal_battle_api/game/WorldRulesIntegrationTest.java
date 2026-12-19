package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class WorldRulesIntegrationTest {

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
    void aPrivateWorldWithItsOwnRules() throws Exception {
        String admin = admin();
        JsonNode world = json(mockMvc.perform(post("/api/v1/admin/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Amigos\",\"speed\":10,\"unitSpeed\":5,\"size\":200,\"hero\":false,\"night\":false,"
                        + "\"morale\":false,\"events\":false,\"beginnerProtectionHours\":0,\"privateWorld\":true}"))
                .andExpect(status().isCreated()));
        String worldId = world.get("id").asText();
        String code = world.get("inviteCode").asText();
        assertThat(code).matches("[A-Z2-9]{8}");
        assertThat(world.get("rules").get("hero").asBoolean()).isFalse();
        assertThat(world.get("rules").get("privateWorld").asBoolean()).isTrue();
        assertThat(world.get("rules").get("beginnerProtectionHours").asLong()).isZero();

        // Hidden from the list and from the public pages; the invitation opens it.
        String big = register("rbig");
        assertThat(worldIds(big)).doesNotContain(worldId);
        clock.advance(Duration.ofMinutes(2));
        assertThat(json(mockMvc.perform(get("/api/v1/public/overview"))).toString()).doesNotContain(worldId);
        join(big, worldId, null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("WORLD_PRIVATE"));
        join(big, worldId, "AAAAAAAA").andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/game/invites/NAOEXISTE").header(HttpHeaders.AUTHORIZATION, "Bearer " + big))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("INVITE_NOT_FOUND"));
        JsonNode invite = json(mockMvc.perform(get("/api/v1/game/invites/" + code.toLowerCase()).header(HttpHeaders.AUTHORIZATION, "Bearer " + big))
                .andExpect(status().isOk()));
        assertThat(invite.get("name").asText()).isEqualTo("Amigos");
        assertThat(invite.get("rules").get("night").asBoolean()).isFalse();
        Player giant = player(big, worldId, json(join(big, worldId, code).andExpect(status().isCreated())));
        assertThat(worldIds(big)).contains(worldId);
        assertThat(json(perform(get("/api/v1/game/villages/" + giant.villageId()), giant)).path("protectedUntil").isString()).isFalse();
        String small = register("rsmall");
        Player sprout = player(small, worldId, json(join(small, worldId, code).andExpect(status().isCreated())));

        // No hero.
        GameVillage village = village(giant);
        village.getBuildings().put(BuildingType.SHRINE, 1);
        village.setWood(5000.0);
        village.setStone(5000.0);
        village.setIron(5000.0);
        village.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(village);
        String base = "/api/v1/game/villages/" + giant.villageId();
        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON).content("{\"unit\":\"HERO\",\"amount\":1}"), giant)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HERO_DISABLED"));

        // No events.
        JsonNode events = json(perform(get("/api/v1/game/worlds/" + worldId + "/events"), giant));
        assertThat(events.path("active").isObject()).isFalse();
        assertThat(events.path("next").isObject()).isFalse();

        // No morale and no night, even when a giant attacks a sprout at 2 in the morning.
        village = village(giant);
        for (BuildingType building : new BuildingType[]{BuildingType.HALL, BuildingType.LUMBER_CAMP, BuildingType.QUARRY,
                BuildingType.IRON_MINE, BuildingType.WAREHOUSE, BuildingType.HOMESTEAD}) {
            village.getBuildings().put(building, 30);
        }
        village.getUnits().put(UnitType.RAIDER, 50);
        VillageEngine.refreshPoints(village);
        villageRepository.save(village);
        assertThat(NightAndMorale.morale(village.getPoints(), village(sprout).getPoints(), false)).isLessThan(1.0);
        String preview = base + "/commands/preview";
        JsonNode travel = json(perform(post(preview).param("targetVillageId", sprout.villageId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"RAIDER\":50}"), giant).andExpect(status().isOk()));
        assertThat(travel.get("morale").asDouble()).isEqualTo(1.0);
        ZonedDateTime now = clock.instant().atZone(NightAndMorale.ZONE);
        Instant landing = now.toLocalDate().plusDays(1).atTime(2, 0).atZone(NightAndMorale.ZONE).toInstant();
        clock.advance(Duration.between(clock.instant(), landing.minusMillis(travel.get("travelMillis").asLong())));
        travel = json(perform(post(preview).param("targetVillageId", sprout.villageId())
                .contentType(MediaType.APPLICATION_JSON).content("{\"RAIDER\":50}"), giant));
        assertThat(travel.get("nightArrival").asBoolean()).isFalse();

        // The administrator can change the link; the old one stops working.
        JsonNode renewed = json(mockMvc.perform(post("/api/v1/admin/worlds/" + worldId + "/invite")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)).andExpect(status().isOk()));
        assertThat(renewed.get("inviteCode").asText()).isNotEqualTo(code);
        mockMvc.perform(get("/api/v1/game/invites/" + code).header(HttpHeaders.AUTHORIZATION, "Bearer " + small))
                .andExpect(status().isNotFound());
    }

    @Test
    void ordinaryWorldsKeepEveryRule() throws Exception {
        String token = register("rnormal");
        JsonNode worlds = json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)));
        JsonNode rules = worlds.get(0).get("rules");
        assertThat(rules.get("hero").asBoolean()).isTrue();
        assertThat(rules.get("night").asBoolean()).isTrue();
        assertThat(rules.get("morale").asBoolean()).isTrue();
        assertThat(rules.get("events").asBoolean()).isTrue();
        assertThat(rules.get("privateWorld").asBoolean()).isFalse();
    }

    @Test
    void aWorldsOwnProtectionIsInRealHours() throws Exception {
        String admin = admin();
        JsonNode world = json(mockMvc.perform(post("/api/v1/admin/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Relampago\",\"speed\":10,\"unitSpeed\":5,\"size\":200,\"beginnerProtectionHours\":2}"))
                .andExpect(status().isCreated()));
        String worldId = world.get("id").asText();
        assertThat(world.get("rules").get("beginnerProtectionHours").asLong()).isEqualTo(2);
        String token = register("rfast");
        Player p = player(token, worldId, json(join(token, worldId, null).andExpect(status().isCreated())));
        Instant until = Instant.parse(json(perform(get("/api/v1/game/villages/" + p.villageId()), p)).get("protectedUntil").asText());
        assertThat(Duration.between(clock.instant(), until)).isEqualTo(Duration.ofHours(2));
    }

    // ---------------------------------------------------------------- helpers

    private String admin() throws Exception {
        String body = "{\"email\":\"admin-boss@example.com\",\"password\":\"password123\"}";
        var login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
        if (login.getStatus() == 200) {
            return objectMapper.readTree(login.getContentAsString()).get("token").asText();
        }
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Chefe\",\"email\":\"admin-boss@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private String register(String prefix) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + prefix + "\",\"email\":\"" + prefix + "-" + suffix + "@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private ResultActions join(String token, String worldId, String code) throws Exception {
        String name = "P" + UUID.randomUUID().toString().substring(0, 8);
        return mockMvc.perform(post("/api/v1/game/worlds/" + worldId + "/join").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + name + "\"" + (code == null ? "" : ",\"inviteCode\":\"" + code + "\"") + "}"));
    }

    private java.util.List<String> worldIds(String token) throws Exception {
        java.util.List<String> ids = new java.util.ArrayList<>();
        json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)))
                .forEach(w -> ids.add(w.get("id").asText()));
        return ids;
    }

    private Player player(String token, String worldId, JsonNode player) {
        return new Player(token, worldId, player.get("id").asText(), player.get("villages").get(0).get("id").asText(), player.get("name").asText());
    }

    private GameVillage village(Player player) {
        return villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, Player player) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + player.token()));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
