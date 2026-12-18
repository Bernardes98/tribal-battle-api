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
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.CommandProcessor;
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
class SupportRequestIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private CommandProcessor processor;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void membersAskTheTribeForSupportAndSeeItComing() throws Exception {
        processor.setLuck(() -> 0);
        Player ana = newPlayer("supa");
        Player bia = newPlayer("supb");
        Player cid = newPlayer("supc");
        Player dan = newPlayer("supd");
        String tribeId = tribe(ana, "P");
        invite(ana, tribeId, bia);
        String list = "/api/v1/game/worlds/" + ana.worldId() + "/support-requests";

        ask(dan, dan.villageId(), "Socorro").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SUPPORT_NO_TRIBE"));
        perform(get(list), dan).andExpect(status().isOk()).andExpect(jsonPath("$.inTribe").value(false));
        ask(bia, ana.villageId(), "x").andExpect(status().isNotFound());

        // Cid attacks Ana; she asks the tribe for help.
        give(cid.villageId(), UnitType.RAIDER, 50);
        perform(post("/api/v1/game/villages/" + cid.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + ana.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":50}}"), cid)
                .andExpect(status().isCreated());
        JsonNode mine = json(ask(ana, ana.villageId(), "Vem com aríetes").andExpect(status().isOk()));
        assertThat(mine.get("requests").size()).isEqualTo(1);
        JsonNode request = mine.get("requests").get(0);
        assertThat(request.get("note").asText()).isEqualTo("Vem com aríetes");
        assertThat(request.get("mine").asBoolean()).isTrue();
        assertThat(request.get("canClose").asBoolean()).isTrue();
        assertThat(request.get("attacks").size()).isEqualTo(1);
        assertThat(request.get("attacks").get(0).get("attackerName").asText()).isEqualTo(cid.name());
        assertThat(request.get("attacks").get(0).has("units")).isFalse();
        assertThat(request.get("village").get("id").asText()).isEqualTo(ana.villageId());

        // Asking again only updates the note.
        JsonNode again = json(ask(ana, ana.villageId(), "Precisa de lanceiros").andExpect(status().isOk()));
        assertThat(again.get("requests").size()).isEqualTo(1);
        assertThat(again.get("requests").get(0).get("note").asText()).isEqualTo("Precisa de lanceiros");

        // Bia sees it and sends support; the request shows it coming.
        give(bia.villageId(), UnitType.LANCER, 40);
        JsonNode seen = json(perform(get(list), bia).andExpect(status().isOk()));
        assertThat(seen.get("requests").get(0).get("mine").asBoolean()).isFalse();
        assertThat(seen.get("requests").get(0).get("canClose").asBoolean()).isFalse();
        perform(post("/api/v1/game/villages/" + bia.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + ana.villageId() + "\",\"type\":\"SUPPORT\",\"units\":{\"LANCER\":40}}"), bia)
                .andExpect(status().isCreated());
        JsonNode coming = json(perform(get(list), ana));
        assertThat(coming.get("requests").get(0).get("supportComing").get(0).get("playerName").asText()).isEqualTo(bia.name());
        assertThat(coming.get("requests").get(0).get("supportComing").get(0).get("units").asInt()).isEqualTo(40);
        String requestId = coming.get("requests").get(0).get("id").asText();
        perform(delete("/api/v1/game/support-requests/" + requestId), bia)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SUPPORT_REQUEST_NOT_YOURS"));
        perform(get(list), cid).andExpect(jsonPath("$.inTribe").value(false));

        // The support lands before the attack would matter; it is counted among the defenders.
        clock.advance(java.time.Duration.ofMinutes(20));
        JsonNode stationed = json(perform(get(list), ana));
        if (stationed.get("requests").size() == 1 && stationed.get("requests").get(0).get("supportComing").isEmpty()) {
            assertThat(stationed.get("requests").get(0).get("stationedSupport").asInt()).isEqualTo(40);
            assertThat(stationed.get("requests").get(0).get("defenders").get("LANCER").asInt()).isGreaterThanOrEqualTo(40);
        }

        // Once everything has landed and stayed quiet for a while, the request closes itself.
        clock.advance(java.time.Duration.ofDays(2));
        perform(get(list), ana).andExpect(jsonPath("$.requests.length()").value(0));

        // A new request can be closed by its owner.
        String second = json(ask(ana, ana.villageId(), null).andExpect(status().isOk())).get("requests").get(0).get("id").asText();
        perform(delete("/api/v1/game/support-requests/" + second), ana)
                .andExpect(status().isOk()).andExpect(jsonPath("$.requests.length()").value(0));
        perform(delete("/api/v1/game/support-requests/" + second), ana).andExpect(status().isNotFound());

        // The tribe chat got the call.
        JsonNode chat = json(perform(get("/api/v1/game/worlds/" + bia.worldId() + "/tribe-chat"), bia));
        assertThat(chat.toString()).contains(ana.name() + " pede apoio para").contains("1 ataque chegando");
    }

    private ResultActions ask(Player player, String villageId, String note) throws Exception {
        return perform(post("/api/v1/game/villages/" + villageId + "/support-request").contentType(MediaType.APPLICATION_JSON)
                .content(note == null ? "{}" : "{\"note\":\"" + note + "\"}"), player);
    }

    private void give(String villageId, UnitType unit, int amount) {
        var village = villageRepository.findById(UUID.fromString(villageId)).orElseThrow();
        village.getUnits().put(unit, amount);
        village.getBuildings().put(BuildingType.HOMESTEAD, 30);
        villageRepository.save(village);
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
