package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.rules.WorldEvent;
import com.tribalbattle.tribal_battle_api.game.service.CommandProcessor;
import org.junit.jupiter.api.BeforeEach;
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
class ProgressIntegrationTest {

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

    @Autowired
    private CommandProcessor processor;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @BeforeEach
    void neutralLuck() {
        processor.setLuck(() -> 0);
    }

    record Player(String token, String worldId, String villageId) {
    }

    @Test
    void questRewardsAreClaimedOnce() throws Exception {
        Player player = newPlayer("quester");
        perform(get("/api/v1/game/worlds/" + player.worldId() + "/quests"), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quests[0].code").value("LUMBER"))
                .andExpect(jsonPath("$.quests[0].status").value("OPEN"))
                .andExpect(jsonPath("$.quests[0].progress").value(1))
                .andExpect(jsonPath("$.ready").value(0));

        perform(post("/api/v1/game/villages/" + player.villageId() + "/quests/LUMBER/claim"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUEST_NOT_DONE"));

        GameVillage village = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        village.getBuildings().put(BuildingType.LUMBER_CAMP, 3);
        village.setWood(0.0);
        village.setStone(0.0);
        village.setIron(0.0);
        villageRepository.save(village);

        perform(get("/api/v1/game/worlds/" + player.worldId() + "/progress"), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.questsReady").value(1));

        perform(post("/api/v1/game/villages/" + player.villageId() + "/quests/lumber/claim"), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quests[0].status").value("CLAIMED"))
                .andExpect(jsonPath("$.claimed").value(1));
        village = villageRepository.findById(village.getId()).orElseThrow();
        assertThat(village.getWood()).isBetween(150.0, 151.0);
        assertThat(village.getStone()).isBetween(100.0, 101.0);

        perform(post("/api/v1/game/villages/" + player.villageId() + "/quests/LUMBER/claim"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUEST_ALREADY_CLAIMED"));
        perform(post("/api/v1/game/villages/" + player.villageId() + "/quests/NOPE/claim"), player)
                .andExpect(status().isNotFound());
        perform(get("/api/v1/game/worlds/" + player.worldId() + "/progress"), player)
                .andExpect(jsonPath("$.questsReady").value(0));
    }

    @Test
    void raidDuringLootMoonEarnsMoreLootMedalsAndRanking() throws Exception {
        Player player = newPlayer("mooner");
        GameWorld world = worldRepository.findById(UUID.fromString(player.worldId())).orElseThrow();
        Instant original = world.getCreatedAt();
        try {
            Instant origin = clock.instant().minus(Duration.ofHours(1));
            setCreatedAt(world.getId(), origin);

            perform(get("/api/v1/game/worlds/" + player.worldId() + "/events"), player)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.active.kind").value("LOOT_MOON"))
                    .andExpect(jsonPath("$.active.label").value("Lua de Saque"))
                    .andExpect(jsonPath("$.next.kind").value("MASONS_FESTIVAL"))
                    .andExpect(jsonPath("$.next.startsAt").value(origin.plus(WorldEvent.CYCLE).toString()));

            GameVillage self = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
            self.getUnits().put(UnitType.RAIDER, 100);
            self.getBuildings().put(BuildingType.HOMESTEAD, 30);
            villageRepository.save(self);

            JsonNode map = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/map")
                    .param("x", self.getX().toString()).param("y", self.getY().toString()).param("radius", "10"), player)
                    .andReturn().getResponse().getContentAsString());
            String barbarianId = null;
            double nearest = Double.MAX_VALUE;
            for (JsonNode village : map.get("villages")) {
                double distance = Math.hypot(village.get("x").asInt() - self.getX(), village.get("y").asInt() - self.getY());
                if (village.get("owner").asText().equals("BARBARIAN") && distance < nearest) {
                    barbarianId = village.get("id").asText();
                    nearest = distance;
                }
            }
            assertThat(barbarianId).isNotNull();
            GameVillage barbarian = villageRepository.findById(UUID.fromString(barbarianId)).orElseThrow();
            barbarian.setWood(50_000.0);
            barbarian.setStone(50_000.0);
            barbarian.setIron(50_000.0);
            barbarian.getBuildings().put(BuildingType.WAREHOUSE, 30);
            villageRepository.save(barbarian);

            perform(post("/api/v1/game/villages/" + player.villageId() + "/commands")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"targetVillageId\":\"" + barbarianId + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":100}}"), player)
                    .andExpect(status().isCreated());
            clock.advance(Duration.ofHours(8));

            JsonNode reports = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/reports"), player)
                    .andReturn().getResponse().getContentAsString());
            JsonNode payload = json(perform(get("/api/v1/game/reports/" + reports.get("reports").get(0).get("id").asText()), player)
                    .andReturn().getResponse().getContentAsString()).get("payload");
            int survivors = 100 - payload.get("attackerTroops").get("lost").path("RAIDER").asInt(0);
            long capacity = payload.get("loot").get("capacity").asLong();
            assertThat(capacity).isEqualTo((long) Math.floor(survivors * UnitType.RAIDER.carry() * 1.5));
            long looted = payload.get("loot").get("wood").asLong()
                    + payload.get("loot").get("stone").asLong()
                    + payload.get("loot").get("iron").asLong();
            assertThat(looted).isBetween(capacity - 2, capacity); // split across resources, rounded down

            perform(get("/api/v1/game/worlds/" + player.worldId() + "/progress"), player)
                    .andExpect(jsonPath("$.newAchievements").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                    .andExpect(jsonPath("$.events.active.kind").value("LOOT_MOON"));
            JsonNode achievements = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/achievements"), player)
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString());
            JsonNode firstRaid = achievements.get("achievements").get(0);
            assertThat(firstRaid.get("code").asText()).isEqualTo("FIRST_RAID");
            assertThat(firstRaid.get("unlockedAt").isNull()).isFalse();
            assertThat(firstRaid.get("seen").asBoolean()).isFalse();
            assertThat(achievements.get("unlocked").asInt()).isGreaterThanOrEqualTo(1);

            perform(post("/api/v1/game/worlds/" + player.worldId() + "/achievements/seen"), player)
                    .andExpect(status().isNoContent());
            perform(get("/api/v1/game/worlds/" + player.worldId() + "/progress"), player)
                    .andExpect(jsonPath("$.newAchievements").value(0))
                    .andExpect(jsonPath("$.questsReady").value(1));

            String playerId = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/me"), player)
                    .andReturn().getResponse().getContentAsString()).get("id").asText();
            perform(get("/api/v1/game/players/" + playerId + "/medals"), player)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].code").value("FIRST_RAID"));

            JsonNode ranking = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/rankings/feats"), player)
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString());
            assertThat(ranking.get("period").asText()).isEqualTo("WEEK");
            assertThat(ranking.get("me").get("LOOT").get("value").asLong()).isEqualTo(looted);
            assertThat(ranking.get("me").get("LOOT").get("me").asBoolean()).isTrue();
            perform(get("/api/v1/game/worlds/" + player.worldId() + "/rankings/feats").param("period", "ALL"), player)
                    .andExpect(jsonPath("$.period").value("ALL"))
                    .andExpect(jsonPath("$.me.LOOT.value").value(looted));
        } finally {
            setCreatedAt(world.getId(), original);
        }
    }

    // ---------------------------------------------------------------- helpers

    /** The creation time is not updatable through JPA, so tests move it with plain SQL. */
    private void setCreatedAt(UUID worldId, Instant createdAt) {
        jdbcTemplate.update("update game_world set created_at = ? where id = ?", java.sql.Timestamp.from(createdAt), worldId);
    }

    private Player newPlayer(String prefix) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String token = json(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + prefix + "\",\"email\":\"" + prefix + "-" + suffix + "@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
        String worldId = json(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getContentAsString()).get(0).get("id").asText();
        JsonNode player = json(mockMvc.perform(post("/api/v1/game/worlds/" + worldId + "/join")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"" + prefix + suffix + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        return new Player(token, worldId, player.get("villages").get(0).get("id").asText());
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, Player player) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + player.token()));
    }

    private JsonNode json(String content) {
        return objectMapper.readTree(content);
    }
}
