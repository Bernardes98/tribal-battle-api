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
class FriendIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.tribalbattle.tribal_battle_api.realtime.RealtimeHub hub;

    @Autowired
    private com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository playerRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void friendsAskAcceptAndSeeEachOther() throws Exception {
        Player ana = newPlayer("fra");
        Player bia = newPlayer("frb");
        Player caio = newPlayer("frc");
        String friends = "/api/v1/game/worlds/" + ana.worldId() + "/friends";

        add(ana, friends, ana.name()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("FRIEND_SELF"));
        add(ana, friends, "ninguem-com-esse-nome").andExpect(status().isNotFound());

        JsonNode sent = json(add(ana, friends, bia.name()).andExpect(status().isOk()));
        assertThat(sent.get("sent").get(0).get("name").asText()).isEqualTo(bia.name());
        assertThat(sent.get("sent").get(0).get("online").asBoolean()).isFalse();
        add(ana, friends, bia.name()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FRIEND_PENDING"));

        // The profile shows the link both ways.
        assertThat(json(perform(get("/api/v1/game/players/" + bia.playerId()), ana)).get("friend").get("status").asText()).isEqualTo("SENT");
        JsonNode biaSeesAna = json(perform(get("/api/v1/game/players/" + ana.playerId()), bia));
        assertThat(biaSeesAna.get("friend").get("status").asText()).isEqualTo("RECEIVED");
        String requestId = biaSeesAna.get("friend").get("requestId").asText();

        // Only the receiver accepts.
        perform(post("/api/v1/game/friends/" + requestId + "/accept"), ana).andExpect(status().isNotFound());
        JsonNode accepted = json(perform(post("/api/v1/game/friends/" + requestId + "/accept"), bia).andExpect(status().isOk()));
        assertThat(accepted.get("received")).isEmpty();
        assertThat(accepted.get("friends").get(0).get("name").asText()).isEqualTo(ana.name());
        assertThat(accepted.get("friends").get(0).get("points").asLong()).isPositive();
        assertThat(json(perform(get(friends), ana)).get("friends").get(0).get("playerId").asText()).isEqualTo(bia.playerId());
        add(bia, friends, ana.name()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FRIEND_EXISTS"));

        // With the game open, a friend shows as online.
        UUID biaUser = playerRepository.findById(UUID.fromString(bia.playerId())).orElseThrow().getUserId();
        var stream = hub.open(biaUser, java.util.Set.of(UUID.fromString(bia.playerId())));
        JsonNode online = json(perform(get(friends), ana));
        assertThat(online.get("online").asInt()).isEqualTo(1);
        assertThat(online.get("friends").get(0).get("online").asBoolean()).isTrue();
        stream.complete();
        assertThat(json(perform(get("/api/v1/game/players/" + ana.playerId()), bia)).get("friend").get("status").asText()).isEqualTo("FRIEND");

        // Adding someone who already asked you accepts right away.
        add(caio, friends, ana.name()).andExpect(status().isOk());
        JsonNode mutual = json(add(ana, friends, caio.name()).andExpect(status().isOk()));
        assertThat(mutual.get("friends")).hasSize(2);
        assertThat(mutual.get("received")).isEmpty();

        // Blocked players cannot ask.
        perform(post("/api/v1/game/worlds/" + ana.worldId() + "/blocks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + caio.name() + "\"}"), bia).andExpect(status().is2xxSuccessful());
        add(caio, friends, bia.name()).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FRIEND_BLOCKED"));

        // Ending a friendship removes it for both.
        String link = json(perform(get(friends), bia)).get("friends").get(0).get("id").asText();
        assertThat(json(perform(delete("/api/v1/game/friends/" + link), bia).andExpect(status().isOk())).get("friends")).isEmpty();
        assertThat(json(perform(get(friends), ana)).get("friends")).hasSize(1);
        perform(delete("/api/v1/game/friends/" + link), caio).andExpect(status().isNotFound());
    }

    private ResultActions add(Player player, String path, String name) throws Exception {
        return perform(post(path).contentType(MediaType.APPLICATION_JSON).content("{\"playerName\":\"" + name + "\"}"), player);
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
