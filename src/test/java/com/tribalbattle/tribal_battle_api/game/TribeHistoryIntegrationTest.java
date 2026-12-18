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
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.VillageRef;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.service.ConquestRecorder;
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
class TribeHistoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameTribeRepository tribeRepository;

    @Autowired
    private ConquestRecorder conquests;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void theTribeKeepsATimelineOfWhatHappened() throws Exception {
        Player founder = newPlayer("hisf");
        Player ana = newPlayer("hisa");
        Player bia = newPlayer("hisb");
        Player rival = newPlayer("hisr");
        String tribeId = tribe(founder, "H");
        String rivalTribe = tribe(rival, "V");
        String history = "/api/v1/game/tribes/" + tribeId + "/history";

        clock.advance(java.time.Duration.ofMinutes(1));
        invite(founder, tribeId, ana);
        clock.advance(java.time.Duration.ofMinutes(1));
        invite(founder, tribeId, bia);
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(put("/api/v1/game/tribes/" + tribeId + "/members/" + ana.playerId() + "/role")
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"LEADER\"}"), founder).andExpect(status().isOk());
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(delete("/api/v1/game/tribes/" + tribeId + "/members/" + bia.playerId()), ana).andExpect(status().isOk());
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(put("/api/v1/game/tribes/" + tribeId + "/relations/" + rivalTribe)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"ENEMY\"}"), founder).andExpect(status().isOk());
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(put("/api/v1/game/tribes/" + tribeId + "/recruiting")
                .contentType(MediaType.APPLICATION_JSON).content("{\"recruiting\":true}"), founder).andExpect(status().isOk());
        clock.advance(java.time.Duration.ofMinutes(1));

        var tribe = tribeRepository.findById(UUID.fromString(tribeId)).orElseThrow();
        tribe.setTreasury(1_000_000);
        tribeRepository.save(tribe);
        perform(post("/api/v1/game/tribes/" + tribeId + "/skills/HARVEST/upgrade"), founder).andExpect(status().isOk());
        clock.advance(java.time.Duration.ofMinutes(1));

        // Ana takes a village from the rival tribe.
        conquests.record(UUID.fromString(ana.worldId()),
                new VillageRef(UUID.fromString(rival.villageId()), "Forte Rival", 510, 470, UUID.fromString(rival.playerId()), rival.name()),
                120, UUID.fromString(ana.playerId()), clock.instant());

        JsonNode all = json(perform(get(history), founder).andExpect(status().isOk()));
        StringBuilder kinds = new StringBuilder();
        all.get("events").forEach(e -> kinds.append(e.get("kind").asText()).append(' '));
        assertThat(kinds.toString().trim())
                .isEqualTo("CONQUERED SKILL RECRUITING RELATION KICKED ROLE JOINED JOINED FOUNDED");
        assertThat(all.get("events").get(0).get("text").asText())
                .isEqualTo(ana.name() + " conquistou Forte Rival (510|470) de " + rival.name() + " [" + tag(rival, rivalTribe) + "].");
        assertThat(all.get("events").get(0).get("x").asInt()).isEqualTo(510);
        assertThat(all.get("events").get(3).get("text").asText()).contains("como inimiga");
        assertThat(all.get("events").get(4).get("text").asText()).isEqualTo(bia.name() + " foi expulso da tribo por " + ana.name() + ".");
        assertThat(all.get("events").get(5).get("text").asText()).isEqualTo(ana.name() + " foi promovido a líder por " + founder.name() + ".");
        assertThat(all.get("counts").get("ALL").asInt()).isEqualTo(9);
        assertThat(all.get("counts").get("MEMBERS").asInt()).isEqualTo(6);
        assertThat(all.get("counts").get("WAR").asInt()).isEqualTo(1);

        JsonNode war = json(perform(get(history).param("filter", "war"), ana).andExpect(status().isOk()));
        assertThat(war.get("filter").asText()).isEqualTo("WAR");
        assertThat(war.get("events").size()).isEqualTo(1);
        JsonNode skills = json(perform(get(history).param("filter", "skills"), ana));
        assertThat(skills.get("events").get(0).get("text").asText()).contains("nível 1");

        // The rival tribe sees the loss and the diplomacy on its side.
        JsonNode rivalHistory = json(perform(get("/api/v1/game/tribes/" + rivalTribe + "/history"), rival));
        assertThat(rivalHistory.get("events").get(0).get("kind").asText()).isEqualTo("LOST");
        assertThat(rivalHistory.get("events").get(0).get("text").asText()).contains("perdeu Forte Rival (510|470) para " + ana.name());
        assertThat(rivalHistory.get("events").get(1).get("text").asText()).contains("marcou a tribo como inimiga");

        // Outsiders and kicked players do not read it; filters are checked.
        perform(get(history), bia).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("TRIBE_NOT_MEMBER"));
        perform(get(history).param("filter", "x"), founder).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TRIBE_HISTORY_FILTER"));

        // The founder leaves: the heir is written down.
        perform(post("/api/v1/game/tribes/" + tribeId + "/leave"), founder).andExpect(status().isNoContent());
        JsonNode after = json(perform(get(history).param("filter", "members"), ana));
        assertThat(after.get("events").get(0).get("kind").asText()).isIn("ROLE", "LEFT");
        assertThat(after.get("events").toString()).contains(founder.name() + " saiu da tribo.")
                .contains(ana.name() + " herdou a liderança da tribo como fundador.");
    }

    private String tag(Player owner, String tribeId) throws Exception {
        return json(perform(get("/api/v1/game/tribes/" + tribeId), owner)).get("tag").asText();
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
