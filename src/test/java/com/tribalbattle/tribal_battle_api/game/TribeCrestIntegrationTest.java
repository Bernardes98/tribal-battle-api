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
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class TribeCrestIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameTribeRepository tribeRepository;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void theTribeHasACoatOfArms() throws Exception {
        Player founder = newPlayer("crf");
        Player member = newPlayer("crm");
        String tribeId = tribe(founder, "B");
        invite(founder, tribeId, member);
        String url = "/api/v1/game/tribes/" + tribeId;

        JsonNode before = json(perform(get(url), member));
        assertThat(before.get("crest").get("shape").asText()).isEqualTo("BANNER");

        String crest = "{\"shape\":\"kite\",\"field\":2,\"pattern\":\"CROSS\",\"accent\":5,\"symbol\":\"WOLF\",\"symbolColor\":7}";
        perform(put(url + "/crest").contentType(MediaType.APPLICATION_JSON).content(crest), member)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));
        perform(put(url + "/crest").contentType(MediaType.APPLICATION_JSON)
                .content("{\"shape\":\"HEATER\",\"field\":9,\"pattern\":\"CROSS\",\"accent\":1,\"symbol\":\"WOLF\",\"symbolColor\":1}"), founder)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TRIBE_CREST"));
        JsonNode saved = json(perform(put(url + "/crest").contentType(MediaType.APPLICATION_JSON).content(crest), founder)
                .andExpect(status().isOk()));
        assertThat(saved.get("crest").get("shape").asText()).isEqualTo("KITE");
        assertThat(saved.get("crest").get("symbol").asText()).isEqualTo("WOLF");

        assertThat(json(perform(get(url), member)).get("crest").get("field").asInt()).isEqualTo(2);
        JsonNode ranking = json(perform(get("/api/v1/game/worlds/" + founder.worldId() + "/ranking"), member));
        boolean found = false;
        for (JsonNode t : ranking.get("tribes")) {
            if (t.get("tribeId").asText().equals(tribeId)) {
                assertThat(t.get("crest").get("shape").asText()).isEqualTo("KITE");
                found = true;
            }
        }
        assertThat(found).isTrue();
        JsonNode political = json(perform(get("/api/v1/game/worlds/" + founder.worldId() + "/political"), member));
        assertThat(political.get("tribes").toString()).contains("\"symbol\":\"WOLF\"");

        JsonNode chat = json(perform(get("/api/v1/game/worlds/" + founder.worldId() + "/tribe-chat"), member));
        assertThat(chat.toString()).contains(founder.name() + " mudou o brasão da tribo.");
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
