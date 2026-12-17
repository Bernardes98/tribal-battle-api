package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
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
class WarIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private CommandProcessor processor;

    @BeforeEach
    void neutralLuck() {
        processor.setLuck(() -> 0);
    }

    record Player(String token, String worldId, String villageId) {
    }

    @Test
    void raidBarbarianVillageAndBringLootHome() throws Exception {
        Player attacker = newPlayer("raider");
        giveUnits(attacker.villageId(), UnitType.RAIDER, 200);
        giveUnits(attacker.villageId(), UnitType.SCOUT, 5);
        GameVillage self = villageRepository.findById(UUID.fromString(attacker.villageId())).orElseThrow();

        JsonNode map = json(perform(get("/api/v1/game/worlds/" + attacker.worldId() + "/map")
                .param("x", self.getX().toString()).param("y", self.getY().toString()).param("radius", "10"), attacker)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        // The nearest barbarian village, so the round trip fits in the wait below.
        String barbarianId = null;
        double nearest = Double.MAX_VALUE;
        boolean ownSeen = false;
        for (JsonNode village : map.get("villages")) {
            double distance = Math.hypot(village.get("x").asInt() - self.getX(), village.get("y").asInt() - self.getY());
            if (village.get("owner").asText().equals("BARBARIAN") && distance < nearest) {
                barbarianId = village.get("id").asText();
                nearest = distance;
            }
            ownSeen |= village.get("id").asText().equals(attacker.villageId());
        }
        assertThat(ownSeen).isTrue();
        assertThat(barbarianId).isNotNull();

        JsonNode command = json(perform(post("/api/v1/game/villages/" + attacker.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + barbarianId + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":200,\"SCOUT\":5}}"), attacker)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("ATTACK"))
                .andReturn().getResponse().getContentAsString());
        assertThat(command.get("cancellable").asBoolean()).isTrue();

        perform(get("/api/v1/game/villages/" + attacker.villageId()), attacker)
                .andExpect(jsonPath("$.units[2].type").value("RAIDER"))
                .andExpect(jsonPath("$.units[2].amount").value(0));

        perform(post("/api/v1/game/villages/" + attacker.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + barbarianId + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":1}}"), attacker)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMAND_NOT_ENOUGH_UNITS"));

        clock.advance(Duration.ofHours(8));

        JsonNode reports = json(perform(get("/api/v1/game/worlds/" + attacker.worldId() + "/reports"), attacker)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(reports.get("unread").asLong()).isEqualTo(1);
        String reportId = reports.get("reports").get(0).get("id").asText();
        assertThat(reports.get("reports").get(0).get("kind").asText()).isEqualTo("ATTACK_WON");

        JsonNode report = json(perform(get("/api/v1/game/reports/" + reportId), attacker)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode payload = report.get("payload");
        assertThat(payload.get("attackerWon").asBoolean()).isTrue();
        assertThat(payload.get("scouted")).isNotNull();
        long looted = payload.get("loot").get("wood").asLong()
                + payload.get("loot").get("stone").asLong()
                + payload.get("loot").get("iron").asLong();
        assertThat(looted).isPositive();

        // Return trip already completed: raiders are back home with the loot
        GameVillage home = villageRepository.findById(UUID.fromString(attacker.villageId())).orElseThrow();
        assertThat(home.unitCount(UnitType.RAIDER)).isGreaterThan(150);
        assertThat(home.getAwayPopulation()).isZero();
    }

    @Test
    void supportDefendsAndCanBeSentHome() throws Exception {
        // Villages settle at random angles on a ring that widens with every player, so waits are generous.
        Player helper = newPlayer("helper");
        Player friend = newPlayer("friend");
        Player enemy = newPlayer("enemy");
        giveUnits(helper.villageId(), UnitType.SWORDSMAN, 100);
        giveUnits(enemy.villageId(), UnitType.RAIDER, 20);

        perform(post("/api/v1/game/villages/" + helper.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + friend.villageId() + "\",\"type\":\"SUPPORT\",\"units\":{\"SWORDSMAN\":100}}"), helper)
                .andExpect(status().isCreated());
        clock.advance(Duration.ofHours(48));

        perform(get("/api/v1/game/villages/" + friend.villageId() + "/movements"), friend)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supportsHere.length()").value(1))
                .andExpect(jsonPath("$.supportsHere[0].units.SWORDSMAN").value(100));

        perform(post("/api/v1/game/villages/" + enemy.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + friend.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":20}}"), enemy)
                .andExpect(status().isCreated());

        perform(get("/api/v1/game/villages/" + friend.villageId() + "/movements"), friend)
                .andExpect(jsonPath("$.commands[0].direction").value("INCOMING"))
                .andExpect(jsonPath("$.commands[0].type").value("ATTACK"))
                .andExpect(jsonPath("$.commands[0].units").doesNotExist());

        clock.advance(Duration.ofHours(48));

        JsonNode enemyReports = json(perform(get("/api/v1/game/worlds/" + enemy.worldId() + "/reports"), enemy)
                .andReturn().getResponse().getContentAsString());
        assertThat(enemyReports.get("reports").get(0).get("kind").asText()).isEqualTo("ATTACK_LOST");
        JsonNode friendReports = json(perform(get("/api/v1/game/worlds/" + friend.worldId() + "/reports"), friend)
                .andReturn().getResponse().getContentAsString());
        assertThat(friendReports.get("reports").get(0).get("kind").asText()).isEqualTo("DEFENSE_WON");

        JsonNode movements = json(perform(get("/api/v1/game/villages/" + helper.villageId() + "/movements"), helper)
                .andReturn().getResponse().getContentAsString());
        String supportId = movements.get("supportsAway").get(0).get("id").asText();
        int left = movements.get("supportsAway").get(0).get("units").get("SWORDSMAN").asInt();
        assertThat(left).isBetween(1, 99);

        perform(post("/api/v1/game/villages/" + helper.villageId() + "/supports/" + supportId + "/return"), helper)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.supportsAway.length()").value(0))
                .andExpect(jsonPath("$.commands[0].type").value("RETURN"));

        clock.advance(Duration.ofHours(48));
        GameVillage home = villageRepository.findById(UUID.fromString(helper.villageId())).orElseThrow();
        perform(get("/api/v1/game/villages/" + helper.villageId()), helper).andExpect(status().isOk());
        home = villageRepository.findById(home.getId()).orElseThrow();
        assertThat(home.unitCount(UnitType.SWORDSMAN)).isEqualTo(left);
        assertThat(home.getAwayPopulation()).isZero();
    }

    @Test
    void commandsCanBeCalledBackEarly() throws Exception {
        Player player = newPlayer("caller");
        Player other = newPlayer("target");
        giveUnits(player.villageId(), UnitType.LANCER, 10);

        JsonNode command = json(perform(post("/api/v1/game/villages/" + player.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + other.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"LANCER\":10}}"), player)
                .andReturn().getResponse().getContentAsString());
        clock.advance(Duration.ofMinutes(2));

        perform(post("/api/v1/game/villages/" + player.villageId() + "/commands/" + command.get("id").asText() + "/cancel"), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("RETURN"));

        clock.advance(Duration.ofMinutes(3));
        GameVillage home = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        perform(get("/api/v1/game/villages/" + player.villageId()), player).andExpect(status().isOk());
        home = villageRepository.findById(home.getId()).orElseThrow();
        assertThat(home.unitCount(UnitType.LANCER)).isEqualTo(10);
    }

    // ---------------------------------------------------------------- helpers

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

    private void giveUnits(String villageId, UnitType unit, int amount) {
        GameVillage village = villageRepository.findById(UUID.fromString(villageId)).orElseThrow();
        village.getUnits().put(unit, amount);
        village.getBuildings().put(BuildingType.HOMESTEAD, 30);
        villageRepository.save(village);
    }

    private ResultActions perform(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, Player player)
            throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + player.token()));
    }

    private JsonNode json(String content) {
        return objectMapper.readTree(content);
    }
}
