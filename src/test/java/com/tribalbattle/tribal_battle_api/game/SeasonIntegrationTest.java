package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
import java.time.Duration;
import java.time.Instant;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Seasons: a short world that closes on its date and gives frames that stay with the account. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class SeasonIntegrationTest {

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
    void seasonClosesOnItsDateAndGivesFramesForGood() throws Exception {
        String admin = admin();
        mockMvc.perform(post("/api/v1/admin/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Temporada curta\",\"seasonDays\":1}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADMIN_WORLD_SEASON"));
        JsonNode world = json(mockMvc.perform(post("/api/v1/admin/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Temporada de Teste\",\"seasonDays\":3,\"size\":300}"))
                .andExpect(status().isCreated()));
        String worldId = world.get("id").asText();
        int season = world.get("season").asInt();
        assertThat(season).isPositive();
        Instant endsAt = Instant.parse(world.get("seasonEndsAt").asText());
        assertThat(Duration.between(clock.instant(), endsAt)).isEqualTo(Duration.ofDays(3));

        String bigToken = register("Campeao");
        Player big = player(bigToken, worldId, json(join(bigToken, worldId, null).andExpect(status().isCreated())));
        String smallToken = register("Vice");
        Player small = player(smallToken, worldId, json(join(smallToken, worldId, null).andExpect(status().isCreated())));
        String tribeTag = "S" + UUID.randomUUID().toString().substring(0, 3).toUpperCase();
        perform(post("/api/v1/game/worlds/" + worldId + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Os Vencedores\",\"tag\":\"" + tribeTag + "\"}"), big).andExpect(status().isCreated());
        GameVillage strong = village(big);
        strong.getBuildings().put(BuildingType.HALL, 15);
        VillageEngine.refreshPoints(strong);
        villageRepository.save(strong);

        // The world lists itself as a season, and the account sees it open.
        JsonNode listed = null;
        for (JsonNode w : json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + bigToken)))) {
            if (w.get("id").asText().equals(worldId)) {
                listed = w;
            }
        }
        assertThat(listed).isNotNull();
        assertThat(listed.get("season").asInt()).isEqualTo(season);
        JsonNode account = json(perform(get("/api/v1/account/seasons"), big).andExpect(status().isOk()));
        assertThat(account.get("rewards")).isEmpty();
        assertThat(account.get("open").toString()).contains(worldId);

        // Live classification: the strong player leads and would take gold.
        JsonNode live = json(perform(get("/api/v1/game/worlds/" + worldId + "/season"), small).andExpect(status().isOk()));
        assertThat(live.get("endedAt").isNull()).isTrue();
        assertThat(live.get("players").get(0).get("name").asText()).isEqualTo(big.name());
        assertThat(live.get("players").get(0).get("tier").asText()).isEqualTo("GOLD");
        assertThat(live.get("me").get("place").asInt()).isEqualTo(2);
        assertThat(live.get("me").get("tier").asText()).isEqualTo("SILVER");
        assertThat(live.get("tribes").get(0).get("tag").asText()).isEqualTo(tribeTag);
        assertThat(live.get("prizes")).hasSize(7);

        // Time is up: the season closes with the leading tribe as winner.
        clock.advance(Duration.ofDays(3).plusMinutes(1));
        JsonNode closed = json(perform(get("/api/v1/game/worlds/" + worldId + "/season"), big).andExpect(status().isOk()));
        assertThat(Instant.parse(closed.get("endedAt").asText())).isEqualTo(endsAt);
        assertThat(closed.get("myTribe").get("tier").asText()).isEqualTo("GOLD");

        // The final classification is frozen: later changes to the villages do not move it.
        GameVillage after = village(big);
        after.getBuildings().put(BuildingType.HALL, 1);
        VillageEngine.refreshPoints(after);
        villageRepository.save(after);
        JsonNode frozen = json(perform(get("/api/v1/game/worlds/" + worldId + "/season"), small));
        assertThat(frozen.get("players").get(0).get("name").asText()).isEqualTo(big.name());
        assertThat(frozen.get("me").get("place").asInt()).isEqualTo(2);

        JsonNode mine = json(perform(get("/api/v1/account/seasons"), big));
        assertThat(mine.get("rewards")).hasSize(2);
        String profileGold = null;
        String crestGold = null;
        for (JsonNode r : mine.get("rewards")) {
            assertThat(r.get("season").asInt()).isEqualTo(season);
            assertThat(r.get("tier").asText()).isEqualTo("GOLD");
            if (r.get("kind").asText().equals("PROFILE")) {
                profileGold = r.get("id").asText();
            } else {
                crestGold = r.get("id").asText();
            }
        }
        assertThat(profileGold).isNotNull();
        assertThat(crestGold).isNotNull();
        JsonNode theirs = json(perform(get("/api/v1/account/seasons"), small));
        assertThat(theirs.get("rewards")).hasSize(1);
        assertThat(theirs.get("rewards").get(0).get("tier").asText()).isEqualTo("SILVER");
        String smallFrame = theirs.get("rewards").get(0).get("id").asText();

        // Choosing frames: only your own, and each in its place.
        perform(put("/api/v1/account/frames").contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileFrameId\":\"" + smallFrame + "\"}"), big).andExpect(status().isNotFound());
        perform(put("/api/v1/account/frames").contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileFrameId\":\"" + crestGold + "\"}"), big).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FRAME_KIND"));
        JsonNode chosen = json(perform(put("/api/v1/account/frames").contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileFrameId\":\"" + profileGold + "\",\"crestFrameId\":\"" + crestGold + "\"}"), big)
                .andExpect(status().isOk()));
        assertThat(chosen.get("profileFrameId").asText()).isEqualTo(profileGold);

        // Others see the frames on the profile.
        JsonNode profile = json(perform(get("/api/v1/game/players/" + big.playerId()), small).andExpect(status().isOk()));
        assertThat(profile.get("frames").get("profile").get("tier").asText()).isEqualTo("GOLD");
        assertThat(profile.get("frames").get("profile").get("season").asInt()).isEqualTo(season);
        assertThat(profile.get("frames").get("crest").get("tier").asText()).isEqualTo("GOLD");
        JsonNode plain = json(perform(get("/api/v1/game/players/" + small.playerId()), big));
        assertThat(plain.get("frames").get("profile").isNull()).isTrue();

        // The hall of fame marks the season, and the rewards are not given twice.
        boolean inHall = false;
        for (JsonNode entry : json(perform(get("/api/v1/game/hall-of-fame"), big)).get("worlds")) {
            if (entry.get("worldId").asText().equals(worldId)) {
                inHall = true;
                assertThat(entry.get("season").asInt()).isEqualTo(season);
                assertThat(entry.get("winner").get("tag").asText()).isEqualTo(tribeTag);
            }
        }
        assertThat(inHall).isTrue();
        perform(get("/api/v1/game/worlds/" + worldId + "/season"), big).andExpect(status().isOk());
        assertThat(json(perform(get("/api/v1/account/seasons"), big)).get("rewards")).hasSize(2);

        // Taking the frames off.
        JsonNode off = json(perform(put("/api/v1/account/frames").contentType(MediaType.APPLICATION_JSON).content("{}"), big));
        assertThat(off.get("profileFrameId").isNull()).isTrue();
    }

    @Test
    void aNormalWorldHasNoSeason() throws Exception {
        String token = register("Normal");
        String worldId = null;
        for (JsonNode w : json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)))) {
            if (worldId == null && w.get("season").isNull() && w.get("endedAt").isNull() && !w.get("rules").get("privateWorld").asBoolean()) {
                worldId = w.get("id").asText();
            }
        }
        assertThat(worldId).isNotNull();
        Player p = player(token, worldId, json(join(token, worldId, null).andExpect(status().isCreated())));
        perform(get("/api/v1/game/worlds/" + worldId + "/season"), p).andExpect(status().isNotFound());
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
