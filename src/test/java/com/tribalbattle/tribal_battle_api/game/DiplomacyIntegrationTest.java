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
class DiplomacyIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void pactsNeedBothTribesAndShowBothSides() throws Exception {
        Player a = newPlayer("dipa");
        Player b = newPlayer("dipb");
        Player c = newPlayer("dipc");
        Player member = newPlayer("dipm");
        String tribeA = tribe(a, "A");
        String tribeB = tribe(b, "B");
        String tribeC = tribe(c, "C");
        invite(a, tribeA, member);

        // Only alliances and NAPs can be proposed, and only by someone with the diplomacy permission.
        propose(a, tribeA, tribeB, "ENEMY").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PACT_TYPE"));
        propose(member, tribeA, tribeB, "ALLY").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));
        propose(a, tribeA, tribeA, "ALLY").andExpect(status().isBadRequest());

        JsonNode sent = json(propose(a, tribeA, tribeB, "ALLY").andExpect(status().isOk()));
        assertThat(sent.get("sent").get(0).get("type").asText()).isEqualTo("ALLY");
        assertThat(sent.get("sent").get(0).get("proposedBy").asText()).isEqualTo(a.name());

        // B sees it as received; nothing is marked yet.
        JsonNode seenByB = json(perform(get("/api/v1/game/tribes/" + tribeB + "/diplomacy"), b).andExpect(status().isOk()));
        assertThat(seenByB.get("canEdit").asBoolean()).isTrue();
        assertThat(seenByB.get("relations")).isEmpty();
        String proposalId = seenByB.get("received").get(0).get("id").asText();

        // A member without the permission can look but not edit; outsiders cannot look.
        JsonNode seenByMember = json(perform(get("/api/v1/game/tribes/" + tribeA + "/diplomacy"), member).andExpect(status().isOk()));
        assertThat(seenByMember.get("canEdit").asBoolean()).isFalse();
        perform(get("/api/v1/game/tribes/" + tribeA + "/diplomacy"), c).andExpect(status().isNotFound());
        // A cannot accept its own proposal.
        perform(post("/api/v1/game/diplomacy/proposals/" + proposalId + "/accept"), a).andExpect(status().isNotFound());

        JsonNode accepted = json(perform(post("/api/v1/game/diplomacy/proposals/" + proposalId + "/accept"), b).andExpect(status().isOk()));
        assertThat(accepted.get("received")).isEmpty();
        JsonNode row = accepted.get("relations").get(0);
        assertThat(row.get("tribe").get("id").asText()).isEqualTo(tribeA);
        assertThat(row.get("ours").asText()).isEqualTo("ALLY");
        assertThat(row.get("theirs").asText()).isEqualTo("ALLY");
        assertThat(row.get("mutual").asBoolean()).isTrue();
        propose(a, tribeA, tribeB, "ALLY").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PACT_EXISTS"));

        // The history of both tribes tells the story.
        assertThat(json(perform(get("/api/v1/game/tribes/" + tribeA + "/history?filter=diplomacy"), a)).toString())
                .contains("propôs aliança").contains("aceitou aliança");

        // A one-sided mark shows up on the other side as "theirs".
        perform(put("/api/v1/game/tribes/" + tribeC + "/relations/" + tribeA).contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"ENEMY\"}"), c).andExpect(status().isOk());
        JsonNode seenByA = json(perform(get("/api/v1/game/tribes/" + tribeA + "/diplomacy"), a));
        JsonNode fromC = null;
        for (JsonNode r : seenByA.get("relations")) {
            if (r.get("tribe").get("id").asText().equals(tribeC)) {
                fromC = r;
            }
        }
        assertThat(fromC).isNotNull();
        assertThat(fromC.get("ours").isNull()).isTrue();
        assertThat(fromC.get("theirs").asText()).isEqualTo("ENEMY");
        assertThat(fromC.get("mutual").asBoolean()).isFalse();

        // Offering back what the other side already offered seals the pact right away.
        propose(c, tribeC, tribeA, "NAP").andExpect(status().isOk());
        JsonNode sealed = json(propose(a, tribeA, tribeC, "NAP").andExpect(status().isOk()));
        assertThat(sealed.get("sent")).isEmpty();
        assertThat(sealed.toString()).contains("\"ours\":\"NAP\",\"theirs\":\"NAP\",\"mutual\":true");

        // Withdraw and decline.
        String toC = json(propose(b, tribeB, tribeC, "NAP")).get("sent").get(0).get("id").asText();
        perform(delete("/api/v1/game/diplomacy/proposals/" + toC + "?tribeId=" + tribeA), a).andExpect(status().isNotFound());
        assertThat(json(perform(delete("/api/v1/game/diplomacy/proposals/" + toC + "?tribeId=" + tribeC), c).andExpect(status().isOk()))
                .get("received")).isEmpty();
        assertThat(json(perform(get("/api/v1/game/tribes/" + tribeB + "/diplomacy"), b)).get("sent")).isEmpty();
    }

    private ResultActions propose(Player player, String tribeId, String otherTribeId, String type) throws Exception {
        return perform(post("/api/v1/game/tribes/" + tribeId + "/diplomacy/proposals").contentType(MediaType.APPLICATION_JSON)
                .content("{\"otherTribeId\":\"" + otherTribeId + "\",\"type\":\"" + type + "\"}"), player);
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
