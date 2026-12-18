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
class TribeCargoIntegrationTest {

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
    void cargosGiveMembersOnlyTheirPermissions() throws Exception {
        Player founder = newPlayer("carf");
        Player dipl = newPlayer("card");
        Player recr = newPlayer("carr");
        Player plain = newPlayer("carp");
        Player rival = newPlayer("carv");
        Player outsider = newPlayer("caro");
        String tribeId = tribe(founder, "C");
        String rivalTribe = tribe(rival, "R");
        clock.advance(java.time.Duration.ofMinutes(1));
        invite(founder, tribeId, dipl);
        invite(founder, tribeId, recr);
        invite(founder, tribeId, plain);
        String cargos = "/api/v1/game/tribes/" + tribeId + "/cargos";

        // First visit creates the suggested cargos.
        JsonNode list = json(perform(get(cargos), plain).andExpect(status().isOk()));
        assertThat(list.get("canEdit").asBoolean()).isFalse();
        assertThat(list.get("cargos").size()).isEqualTo(4);
        assertThat(list.get("cargos").get(0).get("name").asText()).isEqualTo("Diplomata");
        assertThat(list.get("catalog").size()).isEqualTo(7);
        String diplomata = list.get("cargos").get(0).get("id").asText();
        String recrutador = list.get("cargos").get(1).get("id").asText();
        assertThat(json(perform(get(cargos), founder)).get("canEdit").asBoolean()).isTrue();
        perform(get(cargos), outsider).andExpect(status().isNotFound());

        // Plain members can do none of it.
        perform(put("/api/v1/game/tribes/" + tribeId + "/relations/" + rivalTribe)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"ENEMY\"}"), dipl)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));

        // Only the founder hands cargos out.
        perform(put("/api/v1/game/tribes/" + tribeId + "/members/" + dipl.playerId() + "/cargo")
                .contentType(MediaType.APPLICATION_JSON).content("{\"cargoId\":\"" + diplomata + "\"}"), plain)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_FOUNDER_ONLY"));
        clock.advance(java.time.Duration.ofMinutes(1));
        JsonNode tribe = json(perform(put("/api/v1/game/tribes/" + tribeId + "/members/" + dipl.playerId() + "/cargo")
                .contentType(MediaType.APPLICATION_JSON).content("{\"cargoId\":\"" + diplomata + "\"}"), founder)
                .andExpect(status().isOk()));
        assertThat(tribe.get("members").toString()).contains("\"name\":\"Diplomata\"");
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(put("/api/v1/game/tribes/" + tribeId + "/members/" + recr.playerId() + "/cargo")
                .contentType(MediaType.APPLICATION_JSON).content("{\"cargoId\":\"" + recrutador + "\"}"), founder)
                .andExpect(status().isOk());

        // The diplomat sets diplomacy but cannot invite or edit the description.
        perform(put("/api/v1/game/tribes/" + tribeId + "/relations/" + rivalTribe)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"ENEMY\"}"), dipl).andExpect(status().isOk());
        JsonNode seen = json(perform(get("/api/v1/game/tribes/" + tribeId), dipl));
        assertThat(seen.get("permissions").toString()).isEqualTo("[\"DIPLOMACY\"]");
        assertThat(seen.get("canManage").asBoolean()).isFalse();
        perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + outsider.name() + "\"}"), dipl)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("convidar")));
        perform(patch("/api/v1/game/tribes/" + tribeId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"x\"}"), dipl).andExpect(status().isConflict());

        // The recruiter invites, sees invites and opens the tribe, but cannot set diplomacy.
        perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + outsider.name() + "\"}"), recr).andExpect(status().isCreated());
        JsonNode recSeen = json(perform(get("/api/v1/game/tribes/" + tribeId), recr));
        assertThat(recSeen.get("invites").size()).isEqualTo(1);
        assertThat(json(perform(get("/api/v1/game/tribes/" + tribeId), dipl)).get("invites").size()).isZero();
        perform(put("/api/v1/game/tribes/" + tribeId + "/recruiting")
                .contentType(MediaType.APPLICATION_JSON).content("{\"recruiting\":true}"), recr).andExpect(status().isOk());
        perform(put("/api/v1/game/tribes/" + tribeId + "/relations/" + rivalTribe)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"NAP\"}"), recr).andExpect(status().isConflict());
        perform(post("/api/v1/game/tribes/" + tribeId + "/circular").contentType(MediaType.APPLICATION_JSON)
                .content("{\"subject\":\"a\",\"body\":\"b\"}"), recr).andExpect(status().isConflict());

        // A cargo the founder creates: a moderator who can delete other people's topics.
        perform(post(cargos).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Guardião\",\"permissions\":[\"FORUM\"]}"), dipl).andExpect(status().isConflict());
        perform(post(cargos).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Guardião\",\"permissions\":[\"VOAR\"]}"), founder)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TRIBE_CARGO_PERMISSION"));
        perform(post(cargos).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"diplomata\",\"permissions\":[]}"), founder)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRIBE_CARGO_EXISTS"));
        clock.advance(java.time.Duration.ofMinutes(1));
        JsonNode created = json(perform(post(cargos).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Guardião\",\"permissions\":[\"FORUM\"]}"), founder).andExpect(status().isOk()));
        assertThat(created.get("cargos").size()).isEqualTo(5);
        String guardiao = created.get("cargos").get(4).get("id").asText();
        String topic = json(perform(post("/api/v1/game/tribes/" + tribeId + "/forum").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Plano\",\"body\":\"texto\"}"), recr).andExpect(status().isCreated())).get("id").asText();
        perform(delete("/api/v1/game/forum/" + topic), plain).andExpect(status().isConflict());
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(put("/api/v1/game/tribes/" + tribeId + "/members/" + plain.playerId() + "/cargo")
                .contentType(MediaType.APPLICATION_JSON).content("{\"cargoId\":\"" + guardiao + "\"}"), founder)
                .andExpect(status().isOk());
        perform(delete("/api/v1/game/forum/" + topic), plain).andExpect(status().is2xxSuccessful());

        // Editing a cargo changes what its members may do at once.
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(put("/api/v1/game/cargos/" + diplomata).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Embaixador\",\"permissions\":[\"DIPLOMACY\",\"DESCRIPTION\"]}"), founder)
                .andExpect(status().isOk());
        perform(patch("/api/v1/game/tribes/" + tribeId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"Somos fortes\"}"), dipl).andExpect(status().isOk());

        // Deleting a cargo takes it from its members.
        clock.advance(java.time.Duration.ofMinutes(1));
        JsonNode afterDelete = json(perform(delete("/api/v1/game/cargos/" + recrutador), founder).andExpect(status().isOk()));
        assertThat(afterDelete.get("cargos").size()).isEqualTo(4);
        JsonNode recAfter = json(perform(get("/api/v1/game/tribes/" + tribeId), recr));
        assertThat(recAfter.get("permissions").size()).isZero();
        assertThat(recAfter.get("invites").size()).isZero();

        // Leaders keep every permission without a cargo.
        assertThat(json(perform(get("/api/v1/game/tribes/" + tribeId), founder)).get("permissions").size()).isEqualTo(7);

        // The history keeps track of it.
        JsonNode history = json(perform(get("/api/v1/game/tribes/" + tribeId + "/history").param("filter", "members"), founder));
        String text = history.get("events").toString();
        assertThat(text).contains(dipl.name() + " recebeu o cargo Diplomata de " + founder.name() + ".")
                .contains(founder.name() + " criou o cargo Guardião (Moderar o fórum).")
                .contains(founder.name() + " renomeou o cargo Diplomata para Embaixador")
                .contains(founder.name() + " removeu o cargo Recrutador.");

        // Taking a cargo away.
        perform(put("/api/v1/game/tribes/" + tribeId + "/members/" + plain.playerId() + "/cargo")
                .contentType(MediaType.APPLICATION_JSON).content("{\"cargoId\":null}"), founder)
                .andExpect(status().isOk());
        assertThat(json(perform(get("/api/v1/game/tribes/" + tribeId), plain)).get("permissions").size()).isZero();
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
