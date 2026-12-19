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
class TribeApplicationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void playersApplyToRecruitingTribesAndLeadersDecide() throws Exception {
        Player leader = newPlayer("rec");
        Player other = newPlayer("reco");
        Player ana = newPlayer("reca");
        Player bia = newPlayer("recb");
        String tribeId = tribe(leader, "R");
        String otherTribe = tribe(other, "S");
        String recruiting = "/api/v1/game/worlds/" + ana.worldId() + "/recruiting";

        // Closed tribes take no applications.
        apply(ana, tribeId, "Oi").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_NOT_RECRUITING"));

        perform(put("/api/v1/game/tribes/" + tribeId + "/recruiting").contentType(MediaType.APPLICATION_JSON)
                .content("{\"recruiting\":true,\"text\":\"  Procuramos defensores ativos à noite. \"}"), ana)
                .andExpect(status().isNotFound());
        perform(put("/api/v1/game/tribes/" + tribeId + "/recruiting").contentType(MediaType.APPLICATION_JSON)
                .content("{\"recruiting\":true,\"text\":\"  Procuramos defensores ativos à noite. \"}"), leader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recruiting").value(true))
                .andExpect(jsonPath("$.recruitText").value("Procuramos defensores ativos à noite."));
        perform(put("/api/v1/game/tribes/" + otherTribe + "/recruiting").contentType(MediaType.APPLICATION_JSON)
                .content("{\"recruiting\":true}"), other).andExpect(status().isOk());

        JsonNode list = json(perform(get(recruiting), ana));
        assertThat(list.get("inTribe").asBoolean()).isFalse();
        assertThat(list.get("tribes").toString()).contains(tribeId).contains(otherTribe);
        // Each tribe on the list carries its crest, so the list can draw it.
        list.get("tribes").forEach(t -> assertThat(t.get("crest").get("shape").isTextual()).isTrue());

        // Ana applies to both; twice to the same tribe is refused.
        JsonNode applied = json(apply(ana, tribeId, "Jogo todo dia").andExpect(status().isOk()));
        assertThat(applied.get("applications").get(0).get("status").asText()).isEqualTo("PENDING");
        apply(ana, tribeId, "De novo").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION_EXISTS"));
        apply(ana, otherTribe, null).andExpect(status().isOk());
        apply(leader, otherTribe, "x").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION_IN_TRIBE"));
        apply(bia, tribeId, "Quero entrar").andExpect(status().isOk());

        // Leaders see who applied, with points and rank.
        perform(get("/api/v1/game/tribes/" + tribeId), leader).andExpect(jsonPath("$.pendingApplications").value(2));
        JsonNode pending = json(perform(get("/api/v1/game/tribes/" + tribeId + "/applications"), leader).andExpect(status().isOk()));
        assertThat(pending.get("pending").size()).isEqualTo(2);
        assertThat(pending.get("pending").get(0).get("playerName").asText()).isEqualTo(ana.name());
        assertThat(pending.get("pending").get(0).get("message").asText()).isEqualTo("Jogo todo dia");
        assertThat(pending.get("pending").get(0).get("rank").asInt()).isPositive();
        perform(get("/api/v1/game/tribes/" + tribeId + "/applications"), ana).andExpect(status().isNotFound());
        String anaApp = pending.get("pending").get(0).get("id").asText();
        String biaApp = pending.get("pending").get(1).get("id").asText();

        // Accepting Ana makes her a member and closes her other application.
        perform(post("/api/v1/game/applications/" + anaApp + "/accept"), leader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pending.length()").value(1));
        perform(get("/api/v1/game/worlds/" + ana.worldId() + "/tribe"), ana).andExpect(jsonPath("$.tribe.id").value(tribeId));
        JsonNode mine = json(perform(get(recruiting), ana));
        assertThat(mine.get("inTribe").asBoolean()).isTrue();
        assertThat(mine.get("applications").toString()).contains("ACCEPTED").contains("CLOSED").doesNotContain("PENDING");
        perform(get("/api/v1/game/tribes/" + otherTribe + "/applications"), other).andExpect(jsonPath("$.pending.length()").value(0));
        perform(post("/api/v1/game/applications/" + anaApp + "/accept"), leader)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION_DECIDED"));

        // Bia is declined with an answer, which she reads in her list.
        perform(post("/api/v1/game/applications/" + biaApp + "/decline").contentType(MediaType.APPLICATION_JSON)
                .content("{\"answer\":\"Estamos cheios no sul.\"}"), leader).andExpect(status().isOk());
        JsonNode biaList = json(perform(get(recruiting), bia));
        assertThat(biaList.get("applications").get(0).get("status").asText()).isEqualTo("DECLINED");
        assertThat(biaList.get("applications").get(0).get("answer").asText()).isEqualTo("Estamos cheios no sul.");
        assertThat(biaList.get("applications").get(0).get("decidedBy").asText()).isEqualTo(leader.name());

        // Bia applies elsewhere, then takes it back.
        String biaOther = null;
        for (JsonNode app : json(apply(bia, otherTribe, "Outra tentativa").andExpect(status().isOk())).get("applications")) {
            if (app.get("status").asText().equals("PENDING")) {
                biaOther = app.get("id").asText();
            }
        }
        assertThat(biaOther).isNotNull();
        perform(delete("/api/v1/game/applications/" + biaOther), ana).andExpect(status().isNotFound());
        perform(delete("/api/v1/game/applications/" + biaOther), bia)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applications[?(@.id == '" + biaOther + "')].status").value("WITHDRAWN"));
    }

    @Test
    void atMostThreeOpenApplications() throws Exception {
        Player cid = newPlayer("recl");
        for (int i = 0; i < 4; i++) {
            Player leader = newPlayer("recl" + i);
            String tribeId = tribe(leader, "L");
            perform(put("/api/v1/game/tribes/" + tribeId + "/recruiting").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"recruiting\":true}"), leader).andExpect(status().isOk());
            if (i < 3) {
                apply(cid, tribeId, null).andExpect(status().isOk());
            } else {
                apply(cid, tribeId, null).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION_LIMIT"));
            }
        }
    }

    private ResultActions apply(Player player, String tribeId, String message) throws Exception {
        return perform(post("/api/v1/game/tribes/" + tribeId + "/applications").contentType(MediaType.APPLICATION_JSON)
                .content(message == null ? "{}" : "{\"message\":\"" + message + "\"}"), player);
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
