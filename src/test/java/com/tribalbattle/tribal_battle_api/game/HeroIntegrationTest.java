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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class HeroIntegrationTest {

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
    void onlyOneHeroIsSummonedAtTheShrine() throws Exception {
        Player player = newPlayer("hero");
        String base = "/api/v1/game/villages/" + player.villageId();
        String hero = "/api/v1/game/worlds/" + player.worldId() + "/hero";

        perform(get(hero), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NONE"))
                .andExpect(jsonPath("$.shrine").isEmpty())
                .andExpect(jsonPath("$.items.length()").value(8))
                .andExpect(jsonPath("$.itemsFound").value(0));
        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"HERO\",\"amount\":1}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECRUIT_REQUIREMENTS"));

        GameVillage village = village(player);
        village.getBuildings().put(BuildingType.SHRINE, 1);
        stock(village, 1000);

        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"HERO\",\"amount\":2}"), player)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HERO_ONE"));
        JsonNode recruited = json(perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"HERO\",\"amount\":1}"), player).andExpect(status().isOk()));
        assertThat(option(recruited, "HERO").get("maxRecruitable").asInt()).isZero();
        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"HERO\",\"amount\":1}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HERO_EXISTS"));

        JsonNode training = json(perform(get(hero), player));
        assertThat(training.get("status").asText()).isEqualTo("TRAINING");
        assertThat(training.get("shrine").get("id").asText()).isEqualTo(player.villageId());
        clock.advance(Duration.between(clock.instant(), Instant.parse(training.get("readyAt").asText())).plusSeconds(1));
        perform(get(hero), player)
                .andExpect(jsonPath("$.status").value("HOME"))
                .andExpect(jsonPath("$.village.id").value(player.villageId()));
    }

    @Test
    void heroFindsItemsByWinningAndCarriesOne() throws Exception {
        Player player = newPlayer("finder");
        String hero = "/api/v1/game/worlds/" + player.worldId() + "/hero";
        GameVillage self = village(player);
        self.getUnits().put(UnitType.RAIDER, 100);
        self.getUnits().put(UnitType.HERO, 1);
        self.getBuildings().put(BuildingType.HOMESTEAD, 30);
        villageRepository.save(self);

        perform(post(hero + "/equip").contentType(MediaType.APPLICATION_JSON).content("{\"item\":\"ASH_SPEAR\"}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND_YET"));

        String barbarianId = nearestBarbarian(player, self);
        // Other tests may have left troops there: the hero must win this one.
        GameVillage barbarian = villageRepository.findById(UUID.fromString(barbarianId)).orElseThrow();
        barbarian.getUnits().clear();
        barbarian.getBuildings().put(BuildingType.PALISADE, 0);
        villageRepository.save(barbarian);
        perform(post("/api/v1/game/villages/" + player.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + barbarianId + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":100,\"HERO\":1}}"), player)
                .andExpect(status().isCreated());
        perform(get(hero), player).andExpect(jsonPath("$.status").value("AWAY")).andExpect(jsonPath("$.canEquip").value(false));

        JsonNode movements = json(perform(get("/api/v1/game/villages/" + player.villageId() + "/movements"), player));
        Instant arrives = Instant.parse(movements.get("commands").get(0).get("arrivesAt").asText());
        clock.advance(Duration.between(clock.instant(), arrives).plusSeconds(1));

        JsonNode reports = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/reports"), player));
        JsonNode payload = json(perform(get("/api/v1/game/reports/" + reports.get("reports").get(0).get("id").asText()), player))
                .get("payload");
        assertThat(payload.get("attackerWon").asBoolean()).isTrue();
        String found = payload.get("itemFound").asText();
        assertThat(found).isNotBlank();

        // Returning home: the item cannot be changed on the road.
        JsonNode away = json(perform(get(hero), player));
        assertThat(away.get("itemsFound").asInt()).isEqualTo(1);
        perform(post(hero + "/equip").contentType(MediaType.APPLICATION_JSON).content("{\"item\":\"" + found + "\"}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HERO_AWAY"));

        clock.advance(Duration.ofHours(8));
        perform(post(hero + "/equip").contentType(MediaType.APPLICATION_JSON).content("{\"item\":\"" + found + "\"}"), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("HOME"))
                .andExpect(jsonPath("$.equipped").value(found));
        perform(post(hero + "/equip").contentType(MediaType.APPLICATION_JSON).content("{\"item\":null}"), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.equipped").isEmpty());
    }

    // ------------------------------------------------------------- helpers

    private String nearestBarbarian(Player player, GameVillage self) throws Exception {
        JsonNode map = json(perform(get("/api/v1/game/worlds/" + player.worldId() + "/map")
                .param("x", self.getX().toString()).param("y", self.getY().toString()).param("radius", "10"), player));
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
        return barbarianId;
    }

    private GameVillage village(Player player) {
        return villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
    }

    private void stock(GameVillage village, double amount) {
        village.setWood(amount);
        village.setStone(amount);
        village.setIron(amount);
        village.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(village);
    }

    private static JsonNode option(JsonNode village, String unit) {
        for (JsonNode option : village.get("recruitOptions")) {
            if (option.get("type").asText().equals(unit)) {
                return option;
            }
        }
        throw new AssertionError("missing " + unit);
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
