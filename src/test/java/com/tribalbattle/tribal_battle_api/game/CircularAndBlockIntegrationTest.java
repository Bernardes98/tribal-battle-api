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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class CircularAndBlockIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void leadersSendCircularsThatMembersReadButCannotAnswer() throws Exception {
        Player founder = newPlayer("circ");
        Player member = newPlayer("circm");
        Player blocker = newPlayer("circb");
        String tribeId = tribeWith(founder, member, blocker);

        // A member who blocked the founder does not receive it.
        perform(post("/api/v1/game/worlds/" + blocker.worldId() + "/blocks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + founder.name() + "\"}"), blocker).andExpect(status().isOk());

        String circular = "/api/v1/game/tribes/" + tribeId + "/circular";
        perform(post(circular).contentType(MediaType.APPLICATION_JSON)
                .content("{\"subject\":\"Defesa hoje\",\"body\":\"Todos apoiando o norte.\"}"), member)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));
        JsonNode sent = json(perform(post(circular).contentType(MediaType.APPLICATION_JSON)
                .content("{\"subject\":\"Defesa hoje\",\"body\":\"Todos apoiando o norte.\"}"), founder)
                .andExpect(status().isCreated()));
        assertThat(sent.get("circular").asBoolean()).isTrue();
        assertThat(sent.get("canReply").asBoolean()).isFalse();
        assertThat(sent.get("participants").size()).isEqualTo(2);
        String threadId = sent.get("id").asText();

        JsonNode inbox = json(perform(get("/api/v1/game/worlds/" + member.worldId() + "/messages"), member));
        assertThat(inbox.get("threads").get(0).get("circular").asBoolean()).isTrue();
        assertThat(inbox.get("threads").get(0).get("tribeTag").asText()).isNotBlank();
        assertThat(inbox.get("unread").asLong()).isEqualTo(1);
        assertThat(json(perform(get("/api/v1/game/worlds/" + blocker.worldId() + "/messages"), blocker))
                .get("threads").toString()).doesNotContain(threadId);

        perform(post("/api/v1/game/messages/" + threadId + "/replies").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"ok\"}"), member)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CIRCULAR_NO_REPLY"));
    }

    @Test
    void blockedPlayersCannotWriteAndTheirRepliesStayHidden() throws Exception {
        Player ana = newPlayer("blka");
        Player bia = newPlayer("blkb");
        Player cid = newPlayer("blkc");
        String blocks = "/api/v1/game/worlds/" + ana.worldId() + "/blocks";
        String messages = "/api/v1/game/worlds/" + ana.worldId() + "/messages";

        // A group conversation started before the block.
        String threadId = json(perform(post(messages).contentType(MediaType.APPLICATION_JSON)
                .content("{\"to\":[\"" + bia.name() + "\",\"" + cid.name() + "\"],\"subject\":\"Plano\",\"body\":\"Oi\"}"), ana)
                .andExpect(status().isCreated())).get("id").asText();

        perform(post(blocks).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + ana.name() + "\"}"), ana)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BLOCK_SELF"));
        perform(post(blocks).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"" + bia.name() + "\"}"), ana)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players[0].name").value(bia.name()));
        perform(get("/api/v1/game/players/" + bia.playerId()), ana).andExpect(jsonPath("$.blocked").value(true));
        perform(get("/api/v1/game/players/" + ana.playerId()), bia).andExpect(jsonPath("$.blocked").value(false));

        // Neither side can open a new conversation.
        perform(post(messages).contentType(MediaType.APPLICATION_JSON)
                .content("{\"to\":[\"" + ana.name() + "\"],\"subject\":\"Oi\",\"body\":\"Oi\"}"), bia)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MESSAGE_BLOCKED"));
        perform(post(messages).contentType(MediaType.APPLICATION_JSON)
                .content("{\"to\":[\"" + bia.name() + "\"],\"subject\":\"Oi\",\"body\":\"Oi\"}"), ana)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MESSAGE_YOU_BLOCKED"));

        // Bia's reply in the old group: hidden from Ana and not unread for her; Cid sees it.
        perform(get("/api/v1/game/messages/" + threadId), ana).andExpect(status().isOk());
        perform(post("/api/v1/game/messages/" + threadId + "/replies").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Resposta da Bia\"}"), bia).andExpect(status().isOk());
        perform(get("/api/v1/game/worlds/" + ana.worldId() + "/unread"), ana).andExpect(jsonPath("$.messages").value(0));
        perform(get("/api/v1/game/messages/" + threadId), ana)
                .andExpect(jsonPath("$.messages.length()").value(1))
                .andExpect(jsonPath("$.hiddenMessages").value(1));
        perform(get("/api/v1/game/messages/" + threadId), cid)
                .andExpect(jsonPath("$.messages.length()").value(2))
                .andExpect(jsonPath("$.hiddenMessages").value(0));

        // Unblocking shows it again.
        perform(delete(blocks + "/" + bia.playerId()), ana)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.players.length()").value(0));
        perform(get("/api/v1/game/messages/" + threadId), ana).andExpect(jsonPath("$.messages.length()").value(2));
    }

    private String tribeWith(Player founder, Player... members) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String tribeId = json(perform(post("/api/v1/game/worlds/" + founder.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Circular " + suffix + "\",\"tag\":\"C" + suffix + "\"}"), founder)
                .andExpect(status().isCreated())).get("id").asText();
        for (Player member : members) {
            perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"playerName\":\"" + member.name() + "\"}"), founder).andExpect(status().isCreated());
            String inviteId = json(perform(get("/api/v1/game/worlds/" + member.worldId() + "/tribe"), member))
                    .get("invites").get(0).get("id").asText();
            perform(post("/api/v1/game/invites/" + inviteId + "/accept"), member).andExpect(status().isOk());
        }
        return tribeId;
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
