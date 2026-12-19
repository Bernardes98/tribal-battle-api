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
class TribeWarIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.tribalbattle.tribal_battle_api.game.service.WarScore warScore;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void aWarKeepsScoreUntilPeace() throws Exception {
        Player a = newPlayer("wara");
        Player b = newPlayer("warb");
        Player a2 = newPlayer("warc");
        Player outsider = newPlayer("waro");
        String tribeA = tribe(a, "W");
        String tribeB = tribe(b, "X");
        invite(a, tribeA, a2);
        // An alliance offered before the war is dropped when the war starts.
        perform(post("/api/v1/game/tribes/" + tribeB + "/diplomacy/proposals").contentType(MediaType.APPLICATION_JSON)
                .content("{\"otherTribeId\":\"" + tribeA + "\",\"type\":\"ALLY\"}"), b).andExpect(status().isOk());

        declare(a2, tribeA, tribeB).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));
        declare(a, tribeA, tribeA).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WAR_INVALID"));
        JsonNode war = json(declare(a, tribeA, tribeB).andExpect(status().isCreated()));
        String warId = war.get("id").asText();
        assertThat(war.get("active").asBoolean()).isTrue();
        assertThat(war.get("mySide").asText()).isEqualTo("A");
        assertThat(war.get("canAct").asBoolean()).isTrue();
        assertThat(war.get("reason").asText()).isEqualTo("Fronteira norte");
        declare(b, tribeB, tribeA).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WAR_EXISTS"));

        // Both tribes are enemies now, and the pending alliance is gone.
        JsonNode diplomacy = json(perform(get("/api/v1/game/tribes/" + tribeA + "/diplomacy"), a));
        assertThat(diplomacy.get("received")).isEmpty();
        assertThat(diplomacy.toString()).contains("\"ours\":\"ENEMY\",\"theirs\":\"ENEMY\"");

        // Battles between the two tribes count; battles with others do not.
        warScore.attack(UUID.fromString(a2.playerId()), UUID.fromString(b.playerId()), 120, 40, 900, true);
        warScore.attack(UUID.fromString(b.playerId()), UUID.fromString(a.playerId()), 10, 300, 0, false);
        warScore.attack(UUID.fromString(a.playerId()), UUID.fromString(outsider.playerId()), 999, 999, 999, true);

        JsonNode score = json(perform(get("/api/v1/game/wars/" + warId), outsider).andExpect(status().isOk()));
        assertThat(score.get("mySide").isNull()).isTrue();
        assertThat(score.get("canAct").asBoolean()).isFalse();
        JsonNode sideA = score.get("a");
        JsonNode sideB = score.get("b");
        assertThat(sideA.get("attacks").asInt()).isEqualTo(1);
        assertThat(sideA.get("kills").asLong()).isEqualTo(120 + 300);
        assertThat(sideA.get("loot").asLong()).isEqualTo(900);
        assertThat(sideA.get("conquests").asInt()).isEqualTo(1);
        assertThat(sideB.get("attacks").asInt()).isEqualTo(1);
        assertThat(sideB.get("kills").asLong()).isEqualTo(40 + 10);
        assertThat(sideA.get("top").get(0).get("name").asText()).isEqualTo(a2.name());
        assertThat(sideA.get("crest").isObject()).isTrue();

        // The world list and the tribe list show it.
        assertThat(json(perform(get("/api/v1/game/worlds/" + a.worldId() + "/wars"), outsider)).toString()).contains(warId);
        assertThat(json(perform(get("/api/v1/game/tribes/" + tribeB + "/wars"), b)).get("wars").get(0).get("mySide").asText()).isEqualTo("B");

        // Peace: offered by B, cannot be offered twice, accepted by A.
        String peace = "/api/v1/game/wars/" + warId + "/peace?tribeId=";
        assertThat(json(perform(post(peace + tribeB), b).andExpect(status().isOk())).get("peaceOfferedBy").asText()).isEqualTo("B");
        perform(post(peace + tribeB), b).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PEACE_PENDING"));
        perform(post(peace + tribeB), outsider).andExpect(status().isNotFound());
        perform(delete(peace + tribeA), a).andExpect(status().isOk());
        perform(post(peace + tribeB), b).andExpect(status().isOk());
        JsonNode ended = json(perform(post(peace + tribeA), a).andExpect(status().isOk()));
        assertThat(ended.get("active").asBoolean()).isFalse();
        assertThat(ended.get("endReason").asText()).isEqualTo("PEACE");
        perform(post(peace + tribeA), a).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WAR_ENDED"));

        // The enemy marks are gone and the history tells the result.
        assertThat(json(perform(get("/api/v1/game/tribes/" + tribeA + "/diplomacy"), a)).get("relations")).isEmpty();
        String historyA = json(perform(get("/api/v1/game/tribes/" + tribeA + "/history?filter=war"), a)).toString();
        assertThat(historyA).contains("declarou guerra").contains("Fim da guerra").contains("Placar:");

        // A new war can be declared after peace; dissolving a tribe ends it.
        String second = json(declare(b, tribeB, tribeA).andExpect(status().isCreated())).get("id").asText();
        perform(delete("/api/v1/game/tribes/" + tribeB), b).andExpect(status().isNoContent());
        JsonNode afterDissolve = json(perform(get("/api/v1/game/wars/" + second), a));
        assertThat(afterDissolve.get("endReason").asText()).isEqualTo("DISSOLVED");
        assertThat(afterDissolve.get("a").get("exists").asBoolean()).isFalse();
    }

    private ResultActions declare(Player player, String tribeId, String otherTribeId) throws Exception {
        return perform(post("/api/v1/game/tribes/" + tribeId + "/wars").contentType(MediaType.APPLICATION_JSON)
                .content("{\"otherTribeId\":\"" + otherTribeId + "\",\"reason\":\"Fronteira norte\"}"), player);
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
