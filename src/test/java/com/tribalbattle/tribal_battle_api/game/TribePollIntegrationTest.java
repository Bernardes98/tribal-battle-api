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
class TribePollIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void membersVoteAndEveryoneSeesTheResult() throws Exception {
        Player leader = newPlayer("pola");
        Player ana = newPlayer("polb");
        Player bia = newPlayer("polc");
        Player outsider = newPlayer("pold");
        String tribeId = tribe(leader, "P");
        invite(leader, tribeId, ana);
        invite(leader, tribeId, bia);
        String polls = "/api/v1/game/tribes/" + tribeId + "/polls";

        // Only someone with the polls permission opens one, and the rules hold.
        create(ana, polls, "{\"question\":\"Atacar quem?\",\"options\":[\"A\",\"B\"]}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));
        create(leader, polls, "{\"question\":\"Atacar quem?\",\"options\":[\"A\",\"A\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("POLL_OPTIONS"));
        create(leader, polls, "{\"question\":\"Atacar quem?\",\"options\":[\"A\",\"B\"],\"hours\":5}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("POLL_DURATION"));

        JsonNode created = json(create(leader, polls,
                "{\"question\":\"Qual alvo focar esta semana?\",\"options\":[\"Norte\",\"Sul\",\"Leste\"],\"hours\":24}")
                .andExpect(status().isCreated()));
        assertThat(created.get("canCreate").asBoolean()).isTrue();
        JsonNode poll = created.get("polls").get(0);
        String pollId = poll.get("id").asText();
        assertThat(poll.get("open").asBoolean()).isTrue();
        assertThat(poll.get("options")).hasSize(3);
        String north = poll.get("options").get(0).get("id").asText();
        String south = poll.get("options").get(1).get("id").asText();

        JsonNode seenByAna = json(perform(get(polls), ana).andExpect(status().isOk()));
        assertThat(seenByAna.get("canCreate").asBoolean()).isFalse();
        assertThat(seenByAna.get("waiting").asInt()).isEqualTo(1);
        perform(get(polls), outsider).andExpect(status().isNotFound());

        // Single choice: two options is refused; voting again replaces the vote.
        vote(ana, pollId, north, south).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("POLL_SINGLE"));
        vote(ana, pollId, north).andExpect(status().isOk());
        vote(ana, pollId, south).andExpect(status().isOk());
        JsonNode afterBia = json(vote(bia, pollId, south).andExpect(status().isOk()));
        JsonNode result = afterBia.get("polls").get(0);
        assertThat(afterBia.get("waiting").asInt()).isZero();
        assertThat(result.get("voters").asInt()).isEqualTo(2);
        assertThat(result.get("options").get(0).get("votes").asInt()).isZero();
        assertThat(result.get("options").get(1).get("votes").asInt()).isEqualTo(2);
        assertThat(result.get("options").get(1).get("mine").asBoolean()).isTrue();
        assertThat(result.get("options").get(1).get("voters").toString()).contains(ana.name()).contains(bia.name());

        // Taking the vote back.
        assertThat(json(vote(bia, pollId).andExpect(status().isOk())).get("polls").get(0).get("voters").asInt()).isEqualTo(1);

        // A secret, multiple-choice poll shows counts but no names.
        clock.advance(java.time.Duration.ofMinutes(1));
        JsonNode secret = json(create(leader, polls,
                "{\"question\":\"Aceitar aliança com os vizinhos?\",\"options\":[\"Sim\",\"Não\",\"Talvez\"],\"multiple\":true,\"secret\":true}")
                .andExpect(status().isCreated())).get("polls").get(0);
        String secretId = secret.get("id").asText();
        assertThat(secret.get("closesAt").isNull()).isTrue();
        JsonNode multi = json(vote(ana, secretId, secret.get("options").get(0).get("id").asText(), secret.get("options").get(2).get("id").asText())
                .andExpect(status().isOk()));
        JsonNode secretView = null;
        for (JsonNode p : multi.get("polls")) {
            if (p.get("id").asText().equals(secretId)) {
                secretView = p;
            }
        }
        assertThat(secretView.get("options").get(0).get("votes").asInt()).isEqualTo(1);
        assertThat(secretView.get("options").get(0).get("voters")).isEmpty();

        // Closing: not by a plain member, yes by the leader; no more votes after.
        perform(post("/api/v1/game/polls/" + secretId + "/close"), ana).andExpect(status().isConflict());
        perform(post("/api/v1/game/polls/" + secretId + "/close"), leader).andExpect(status().isOk());
        vote(ana, secretId, secret.get("options").get(1).get("id").asText())
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("POLL_CLOSED"));

        // The first poll closes by itself after its time.
        clock.advance(java.time.Duration.ofHours(25));
        JsonNode later = json(perform(get(polls), ana));
        for (JsonNode p : later.get("polls")) {
            assertThat(p.get("open").asBoolean()).isFalse();
            assertThat(p.get("endedAt").isNull()).isFalse();
        }
        vote(ana, pollId, north).andExpect(status().isConflict());

        // Deleting.
        assertThat(json(perform(delete("/api/v1/game/polls/" + pollId), leader).andExpect(status().isOk())).get("polls")).hasSize(1);
    }

    private ResultActions create(Player player, String path, String body) throws Exception {
        return perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body), player);
    }

    private ResultActions vote(Player player, String pollId, String... optionIds) throws Exception {
        String ids = String.join("\",\"", optionIds);
        return perform(put("/api/v1/game/polls/" + pollId + "/vote").contentType(MediaType.APPLICATION_JSON)
                .content(optionIds.length == 0 ? "{\"optionIds\":[]}" : "{\"optionIds\":[\"" + ids + "\"]}"), player);
    }

    private void invite(Player manager, String tribeId, Player invitee) throws Exception {
        String inviteId = json(perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + invitee.name() + "\"}"), manager).andExpect(status().isCreated())).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), invitee).andExpect(status().isOk());
    }

    private String tribe(Player founder, String prefix) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        return json(perform(post("/api/v1/game/worlds/" + founder.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Recruta " + prefix + suffix + "\",\"tag\":\"" + prefix + suffix + "\"}"), founder)
                .andExpect(status().isCreated())).get("id").asText();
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
