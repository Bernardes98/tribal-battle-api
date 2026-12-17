package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class TutorialIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void walksForwardChecksTheUpgradeAndPaysOnce() throws Exception {
        Player p = newPlayer("novice");
        perform(get("/api/v1/game/worlds/" + p.worldId() + "/me"), p)
                .andExpect(jsonPath("$.tutorialStep").value(0));

        step(p, 3).andExpect(status().isOk()).andExpect(jsonPath("$.step").value(3));
        // Going back changes nothing.
        step(p, 1).andExpect(status().isOk()).andExpect(jsonPath("$.step").value(3));
        // Past the upgrade step only once the lumber camp is really upgraded.
        step(p, 6).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TUTORIAL_UPGRADE_FIRST"));
        perform(post("/api/v1/game/villages/" + p.villageId() + "/tutorial/finish"), p)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TUTORIAL_NOT_DONE"));

        perform(post("/api/v1/game/villages/" + p.villageId() + "/build").contentType(MediaType.APPLICATION_JSON)
                .content("{\"building\":\"LUMBER_CAMP\"}"), p).andExpect(status().isOk());
        step(p, 9).andExpect(status().isOk()).andExpect(jsonPath("$.step").value(9));
        step(p, 10).andExpect(status().isBadRequest());

        GameVillage before = villageRepository.findById(UUID.fromString(p.villageId())).orElseThrow();
        long woodBefore = Math.round(before.getWood());
        JsonNode done = json(perform(post("/api/v1/game/villages/" + p.villageId() + "/tutorial/finish"), p)
                .andExpect(status().isOk()));
        assertThat(done.get("finished").asBoolean()).isTrue();
        assertThat(done.get("step").asInt()).isEqualTo(10);
        GameVillage after = villageRepository.findById(UUID.fromString(p.villageId())).orElseThrow();
        assertThat(Math.round(after.getWood())).isGreaterThanOrEqualTo(woodBefore + 250);

        perform(post("/api/v1/game/villages/" + p.villageId() + "/tutorial/finish"), p)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TUTORIAL_FINISHED"));
        perform(get("/api/v1/game/worlds/" + p.worldId() + "/me"), p)
                .andExpect(jsonPath("$.tutorialStep").value(10));
    }

    @Test
    void skippingEndsWithoutReward() throws Exception {
        Player p = newPlayer("skipper");
        perform(post("/api/v1/game/villages/" + p.villageId() + "/tutorial/skip"), p)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finished").value(true));
        perform(post("/api/v1/game/villages/" + p.villageId() + "/tutorial/finish"), p)
                .andExpect(status().isConflict());
        step(p, 2).andExpect(status().isOk()).andExpect(jsonPath("$.step").value(10));
    }

    @Test
    void onlyTheOwnerMovesTheTutorial() throws Exception {
        Player owner = newPlayer("owner");
        Player other = newPlayer("other");
        step(new Player(other.token(), owner.worldId(), owner.playerId(), owner.villageId(), owner.name()), 2)
                .andExpect(status().isNotFound());
    }

    private ResultActions step(Player p, int step) throws Exception {
        return perform(post("/api/v1/game/villages/" + p.villageId() + "/tutorial")
                .contentType(MediaType.APPLICATION_JSON).content("{\"step\":" + step + "}"), p);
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
