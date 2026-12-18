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

import java.time.Duration;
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
class TribeChatIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void membersTalkAndTheGameAddsSystemLines() throws Exception {
        Player leader = newPlayer("chefe");
        Player mate = newPlayer("colega");
        Player outsider = newPlayer("fora");
        String tribeId = json(perform(post("/api/v1/game/worlds/" + leader.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Chat " + leader.name() + "\",\"tag\":\"C" + leader.name().substring(5, 9) + "\"}"), leader)
                .andExpect(status().isCreated())).get("id").asText();
        String inviteId = json(perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + mate.name() + "\"}"), leader)).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), mate).andExpect(status().isOk());

        // Your own system line is not news to you; the leader has one new line (the welcome).
        perform(get(chat(leader) + "/unread"), leader).andExpect(jsonPath("$.unread").value(1));
        // The mate sees the history, and none of it counts as new for them.
        JsonNode chat = json(perform(get(chat(mate)), mate).andExpect(status().isOk()));
        assertThat(chat.get("inTribe").asBoolean()).isTrue();
        assertThat(chat.get("messages")).hasSize(2);
        assertThat(chat.get("messages").get(0).get("body").asText()).contains("fundou a tribo");
        assertThat(chat.get("messages").get(1).get("body").asText()).contains(mate.name()).contains("entrou na tribo");
        assertThat(chat.get("messages").get(1).get("system").asBoolean()).isTrue();
        assertThat(chat.get("unread").asLong()).isZero();
        long lastSeen = chat.get("messages").get(1).get("id").asLong();

        say(leader, "Bom dia,\\ntribo!").andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Bom dia, tribo!"))
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.playerName").value(leader.name()));
        say(leader, "de novo").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHAT_TOO_FAST"));
        clock.advance(Duration.ofSeconds(2));
        say(leader, "Ataque às 20h").andExpect(status().isCreated());
        say(leader, "   ").andExpect(status().isBadRequest());

        JsonNode fresh = json(perform(get(chat(mate) + "?after=" + lastSeen), mate));
        assertThat(fresh.get("messages")).hasSize(2);
        assertThat(fresh.get("messages").get(1).get("body").asText()).isEqualTo("Ataque às 20h");
        assertThat(fresh.get("messages").get(1).get("mine").asBoolean()).isFalse();
        perform(get(chat(mate) + "/unread"), mate).andExpect(jsonPath("$.unread").value(2));
        // Writing marks everything up to your own line as seen.
        perform(get(chat(leader) + "/unread"), leader).andExpect(jsonPath("$.unread").value(0));

        perform(post(chat(mate) + "/read").param("upTo", String.valueOf(Long.MAX_VALUE)), mate)
                .andExpect(jsonPath("$.unread").value(0));

        perform(get(chat(outsider)), outsider).andExpect(jsonPath("$.inTribe").value(false));
        say(outsider, "oi").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHAT_NO_TRIBE"));

        perform(delete("/api/v1/game/tribes/" + tribeId + "/members/" + mate.playerId()), leader).andExpect(status().isOk());
        JsonNode after = json(perform(get(chat(leader)), leader));
        JsonNode messages = after.get("messages");
        assertThat(messages.get(messages.size() - 1).get("body").asText()).contains(mate.name()).contains("expulso");
        perform(get(chat(mate)), mate).andExpect(jsonPath("$.inTribe").value(false));
    }

    private String chat(Player p) {
        return "/api/v1/game/worlds/" + p.worldId() + "/tribe-chat";
    }

    private ResultActions say(Player p, String body) throws Exception {
        return perform(post(chat(p)).contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"" + body + "\"}"), p);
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

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
