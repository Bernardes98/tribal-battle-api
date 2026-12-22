package com.tribalbattle.tribal_battle_api.game;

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
class MerchantIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository villageRepository;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void merchantComesTradesAndRunsOutOfStock() throws Exception {
        Player ana = newPlayer("mca");
        String path = "/api/v1/game/villages/" + ana.villageId() + "/merchant";

        // Wait for the merchant if he is away.
        JsonNode first = json(perform(get(path), ana).andExpect(status().isOk()));
        assertThat(first.get("enabled").asBoolean()).isTrue();
        if (!first.get("present").asBoolean()) {
            perform(post(path + "/0"), ana).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MERCHANT_AWAY"));
            java.time.Instant next = java.time.Instant.parse(first.get("nextVisitAt").asText());
            clock.advance(java.time.Duration.between(clock.instant(), next).plusMinutes(1));
        }
        JsonNode here = json(perform(get(path), ana));
        assertThat(here.get("present").asBoolean()).isTrue();
        assertThat(here.get("offers")).hasSize(3);
        JsonNode offer = here.get("offers").get(0);
        assertThat(offer.get("give").get("resource").asText()).isNotEqualTo(offer.get("get").get("resource").asText());
        assertThat(offer.get("get").get("amount").asLong()).isGreaterThan(offer.get("give").get("amount").asLong());
        assertThat(offer.get("stockLeft").asInt()).isEqualTo(offer.get("stockTotal").asInt());

        // Poor village: cannot pay.
        var village = villageRepository.findById(UUID.fromString(ana.villageId())).orElseThrow();
        village.setWood(0.0); village.setStone(0.0); village.setIron(0.0);
        villageRepository.save(village);
        perform(post(path + "/0"), ana).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ENOUGH_RESOURCES"));

        village = villageRepository.findById(UUID.fromString(ana.villageId())).orElseThrow();
        village.setWood(3000.0); village.setStone(3000.0); village.setIron(3000.0);
        villageRepository.save(village);
        JsonNode after = json(perform(post(path + "/0"), ana).andExpect(status().isOk()));
        assertThat(after.get("offers").get(0).get("taken").asBoolean()).isTrue();
        assertThat(after.get("offers").get(0).get("stockLeft").asInt()).isEqualTo(offer.get("stockTotal").asInt() - 1);
        perform(post(path + "/0"), ana).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MERCHANT_TAKEN"));
        perform(post(path + "/7"), ana).andExpect(status().isNotFound());

        // The other offers stay the same for everyone in the world.
        Player bia = newPlayer("mcb");
        JsonNode biaView = json(perform(get("/api/v1/game/villages/" + bia.villageId() + "/merchant"), bia));
        if (biaView.get("present").asBoolean() && biaView.get("leavesAt").asText().equals(after.get("leavesAt").asText())) {
            assertThat(biaView.get("offers").get(1).get("give")).isEqualTo(after.get("offers").get(1).get("give"));
            assertThat(biaView.get("offers").get(0).get("taken").asBoolean()).isFalse();
        }

        // He leaves after 3 hours.
        clock.advance(java.time.Duration.ofHours(3));
        JsonNode gone = json(perform(get(path), ana));
        assertThat(gone.get("present").asBoolean()).isFalse();
        assertThat(gone.get("offers")).isEmpty();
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

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }
}
