package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.Technology;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class ResearchIntegrationTest {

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
    void forgeResearchUnlocksUnits() throws Exception {
        Player player = newPlayer("smith");
        GameVillage village = village(player);
        village.getBuildings().put(BuildingType.BARRACKS, 2);
        village.getBuildings().put(BuildingType.WAREHOUSE, 20);
        stock(village, 20000);

        String base = "/api/v1/game/villages/" + player.villageId();
        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"SWORDSMAN\",\"amount\":1}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECRUIT_RESEARCH"));
        JsonNode villageView = json(perform(get(base), player));
        JsonNode swordsman = option(villageView, "SWORDSMAN");
        assertThat(swordsman.get("researched").asBoolean()).isFalse();
        assertThat(swordsman.get("available").asBoolean()).isFalse();
        assertThat(option(villageView, "LANCER").get("researched").asBoolean()).isTrue();

        perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"UNIT_SWORDSMAN\"}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESEARCH_BUILDING"));

        village = village(player);
        village.getBuildings().put(BuildingType.FORGE, 1);
        villageRepository.save(village);

        JsonNode started = json(perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"UNIT_SWORDSMAN\"}"), player)
                .andExpect(status().isOk()));
        assertThat(started.get("queue").size()).isEqualTo(1);
        assertThat(technology(started, "UNIT_SWORDSMAN").get("queuedLevel").asInt()).isEqualTo(1);
        assertThat(technology(started, "UNIT_RAIDER").get("blocker").asText()).isEqualTo("BUSY");
        // The village research tree has its own queue.
        assertThat(technology(started, "HARVEST").get("blocker").asText()).isEqualTo("BUILDING");

        perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"UNIT_RAIDER\"}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESEARCH_BUSY"));
        perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"NOPE\"}"), player)
                .andExpect(status().isBadRequest());

        Instant finishes = Instant.parse(started.get("queue").get(0).get("finishesAt").asText());
        clock.advance(Duration.between(clock.instant(), finishes).plusSeconds(1));

        JsonNode done = json(perform(get(base + "/research"), player));
        assertThat(done.get("queue").size()).isZero();
        assertThat(technology(done, "UNIT_SWORDSMAN").get("level").asInt()).isEqualTo(1);
        assertThat(technology(done, "UNIT_SWORDSMAN").get("next").isNull()).isTrue();

        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"SWORDSMAN\",\"amount\":2}"), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recruitQueue[0].unit").value("SWORDSMAN"));
    }

    @Test
    void researchCanBeCancelledForFullRefund() throws Exception {
        Player player = newPlayer("undo");
        GameVillage village = village(player);
        village.getBuildings().put(BuildingType.FORGE, 2);
        village.getBuildings().put(BuildingType.WAREHOUSE, 20);
        stock(village, 10000);

        String base = "/api/v1/game/villages/" + player.villageId();
        JsonNode started = json(perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"ARMS\"}"), player).andExpect(status().isOk()));
        long cost = Technology.ARMS.costFor(1).wood();
        assertThat(wood(player)).isEqualTo(10000 - cost);

        String orderId = started.get("queue").get(0).get("id").asText();
        perform(delete(base + "/research/" + orderId), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queue.length()").value(0));
        assertThat(wood(player)).isEqualTo(10000);
    }

    @Test
    void villageResearchBoostsProductionAndStorage() throws Exception {
        Player player = newPlayer("farm");
        GameVillage village = village(player);
        village.getBuildings().put(BuildingType.HALL, 5);
        village.getBuildings().put(BuildingType.WAREHOUSE, 10);
        village.getBuildings().put(BuildingType.LUMBER_CAMP, 10);
        stock(village, 5000);
        String base = "/api/v1/game/villages/" + player.villageId();

        JsonNode before = json(perform(get(base), player));
        double production = before.get("production").get("wood").asDouble();
        long storage = before.get("storageCapacity").asLong();

        perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"GRANARY\"}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESEARCH_PREREQUISITE"));

        JsonNode started = json(perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"HARVEST\"}"), player).andExpect(status().isOk()));
        clock.advance(Duration.between(clock.instant(),
                Instant.parse(started.get("queue").get(0).get("finishesAt").asText())).plusSeconds(1));

        JsonNode after = json(perform(get(base), player));
        assertThat(after.get("production").get("wood").asDouble()).isCloseTo(production * 1.1, org.assertj.core.data.Offset.offset(0.01));

        started = json(perform(post(base + "/research").contentType(MediaType.APPLICATION_JSON)
                .content("{\"technology\":\"GRANARY\"}"), player).andExpect(status().isOk()));
        clock.advance(Duration.between(clock.instant(),
                Instant.parse(started.get("queue").get(0).get("finishesAt").asText())).plusSeconds(1));
        JsonNode research = json(perform(get(base + "/research"), player));
        assertThat(research.get("bonuses").get("production").asDouble()).isEqualTo(0.1);
        assertThat(research.get("bonuses").get("storage").asDouble()).isEqualTo(0.15);
        assertThat(json(perform(get(base), player)).get("storageCapacity").asLong())
                .isEqualTo(Math.round(storage * 1.15));
    }

    @Test
    void courtMintsCoinsAndEmissariesGetPricier() throws Exception {
        Player player = newPlayer("mint");
        GameVillage village = village(player);
        String base = "/api/v1/game/villages/" + player.villageId();

        perform(post(base + "/court/mint").contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MINT_NO_COURT"));

        village = village(player);
        village.getBuildings().put(BuildingType.COURT, 1);
        village.getBuildings().put(BuildingType.WAREHOUSE, 30);
        village.getBuildings().put(BuildingType.HOMESTEAD, 30);
        stock(village, 60000);

        JsonNode court = json(perform(get(base + "/court"), player));
        assertThat(court.get("coins").asInt()).isZero();
        assertThat(court.get("maxMintable").asInt()).isEqualTo(4);
        assertThat(court.get("nextEmissaryCoins").asInt()).isEqualTo(1);

        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"EMISSARY\",\"amount\":1}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECRUIT_COINS"));

        JsonNode minted = json(perform(post(base + "/court/mint").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":2}"), player).andExpect(status().isOk()));
        assertThat(minted.get("coins").asInt()).isEqualTo(2);
        assertThat(wood(player)).isEqualTo(60000 - 2 * 12000);

        JsonNode recruited = json(perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"EMISSARY\",\"amount\":1}"), player).andExpect(status().isOk()));
        assertThat(recruited.get("coins").asInt()).isEqualTo(1);
        assertThat(option(recruited, "EMISSARY").get("coinCost").asInt()).isEqualTo(2);

        // The second emissary costs two coins: one is not enough.
        perform(post(base + "/recruit").contentType(MediaType.APPLICATION_JSON)
                .content("{\"unit\":\"EMISSARY\",\"amount\":1}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECRUIT_COINS"));
        assertThat(json(perform(get(base + "/court"), player)).get("emissariesOwned").asInt()).isEqualTo(1);

        // Cancelling the training gives the coin back.
        String orderId = recruited.get("recruitQueue").get(0).get("id").asText();
        perform(delete(base + "/recruit/" + orderId), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coins").value(2));
        assertThat(json(perform(get(base + "/court"), player)).get("nextEmissaryCoins").asInt()).isEqualTo(1);
    }

    @Test
    void merchantsCarryCoinsBetweenOwnVillagesOnly() throws Exception {
        Player player = newPlayer("gold");
        Player other = newPlayer("rival");
        GameVillage home = village(player);
        home.getBuildings().put(BuildingType.MARKET, 5);
        home.setCoins(3);
        stock(home, 1000);
        GameVillage second = secondVillage(home);
        String market = "/api/v1/game/villages/" + player.villageId() + "/market";

        perform(post(market + "/transports").contentType(MediaType.APPLICATION_JSON)
                .content(coinCargo(other.villageId(), 1)), player)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COINS_OWN_VILLAGES_ONLY"));
        perform(post(market + "/transports").contentType(MediaType.APPLICATION_JSON)
                .content(coinCargo(second.getId().toString(), 4)), player)
                .andExpect(status().isConflict());

        JsonNode sent = json(perform(post(market + "/transports").contentType(MediaType.APPLICATION_JSON)
                .content(coinCargo(second.getId().toString(), 2)), player).andExpect(status().isOk()));
        assertThat(sent.get("coins").asInt()).isEqualTo(1);
        assertThat(sent.get("merchantsAvailable").asInt()).isEqualTo(sent.get("merchantsTotal").asInt() - 2);
        assertThat(sent.get("transports").get(0).get("coins").asInt()).isEqualTo(2);

        Instant arrives = Instant.parse(sent.get("transports").get(0).get("arrivesAt").asText());
        clock.advance(Duration.between(clock.instant(), arrives).plusSeconds(1));
        perform(get("/api/v1/game/villages/" + second.getId()), player)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.coins").value(2));
    }

    // ------------------------------------------------------------- helpers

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

    private GameVillage secondVillage(GameVillage home) {
        for (int dx = 1; dx < 20; dx++) {
            int x = home.getX() + dx;
            int y = home.getY();
            if (!villageRepository.existsByWorldIdAndXAndY(home.getWorldId(), x, y)) {
                GameVillage village = GameVillage.builder()
                        .worldId(home.getWorldId())
                        .playerId(home.getPlayerId())
                        .name("Segunda")
                        .x(x)
                        .y(y)
                        .build();
                VillageEngine.initialize(village, clock.instant());
                return villageRepository.save(village);
            }
        }
        throw new IllegalStateException("no free spot");
    }

    private long wood(Player player) throws Exception {
        return json(perform(get("/api/v1/game/villages/" + player.villageId()), player)).get("resources").get("wood").asLong();
    }

    private static JsonNode option(JsonNode village, String unit) {
        for (JsonNode option : village.get("recruitOptions")) {
            if (option.get("type").asText().equals(unit)) {
                return option;
            }
        }
        throw new AssertionError("missing " + unit);
    }

    private static JsonNode technology(JsonNode research, String code) {
        for (JsonNode technology : research.get("technologies")) {
            if (technology.get("code").asText().equals(code)) {
                return technology;
            }
        }
        throw new AssertionError("missing " + code);
    }

    private static String coinCargo(String target, int coins) {
        return "{\"targetVillageId\":\"" + target + "\",\"wood\":0,\"stone\":0,\"iron\":0,\"coins\":" + coins + "}";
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
