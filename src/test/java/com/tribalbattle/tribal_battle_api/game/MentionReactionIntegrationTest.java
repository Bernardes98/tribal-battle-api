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
class MentionReactionIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private com.tribalbattle.tribal_battle_api.game.service.SocialService social;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void mentionsReactionsAndQuotes() throws Exception {
        Player leader = newPlayer("lider");
        Player mate = newPlayer("parce");
        Player outsider = newPlayer("estra");
        String tribeId = json(perform(post("/api/v1/game/worlds/" + leader.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Men " + leader.name() + "\",\"tag\":\"M" + leader.name().substring(5, 9) + "\"}"), leader)
                .andExpect(status().isCreated())).get("id").asText();
        String inviteId = json(perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + mate.name() + "\"}"), leader)).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), mate).andExpect(status().isOk());

        // Mentions match tribe members only, as whole names, never the author.
        UUID tribe = UUID.fromString(tribeId);
        UUID leaderId = UUID.fromString(leader.playerId());
        assertThat(social.mentioned(tribe, leaderId, "Bora atacar, @" + mate.name() + "!")).extracting("name").containsExactly(mate.name());
        assertThat(social.mentioned(tribe, leaderId, "@" + mate.name().toUpperCase() + " vem")).hasSize(1);
        assertThat(social.mentioned(tribe, leaderId, "@" + mate.name() + "x")).isEmpty();
        assertThat(social.mentioned(tribe, leaderId, "oi @" + outsider.name())).isEmpty();
        assertThat(social.mentioned(tribe, leaderId, "eu sou @" + leader.name())).isEmpty();

        // A quoted reply carries the original's author and text.
        clock.advance(Duration.ofSeconds(5));
        JsonNode first = json(say(leader, "Ataque às 20h, @" + mate.name()).andExpect(status().isCreated()));
        long firstId = first.get("id").asLong();
        clock.advance(Duration.ofSeconds(5));
        JsonNode reply = json(perform(post(chat(mate)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Estarei lá\",\"quoteId\":" + firstId + "}"), mate).andExpect(status().isCreated()));
        assertThat(reply.get("quote").get("author").asText()).isEqualTo(leader.name());
        assertThat(reply.get("quote").get("excerpt").asText()).startsWith("Ataque às 20h");
        clock.advance(Duration.ofSeconds(5));
        perform(post(chat(mate)).contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"x\",\"quoteId\":999999}"), mate)
                .andExpect(status().isNotFound());

        // Reactions toggle, count per code, and stay inside the tribe.
        String react = "/api/v1/game/worlds/" + leader.worldId() + "/reactions";
        perform(post(react).contentType(MediaType.APPLICATION_JSON).content("{\"target\":\"CHAT:" + firstId + "\",\"code\":\"SWORD\"}"), mate)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reactions[0].code").value("SWORD"))
                .andExpect(jsonPath("$.reactions[0].count").value(1))
                .andExpect(jsonPath("$.reactions[0].mine").value(true));
        perform(post(react).contentType(MediaType.APPLICATION_JSON).content("{\"target\":\"CHAT:" + firstId + "\",\"code\":\"sword\"}"), leader)
                .andExpect(jsonPath("$.reactions[0].count").value(2));
        perform(post(react).contentType(MediaType.APPLICATION_JSON).content("{\"target\":\"CHAT:" + firstId + "\",\"code\":\"SWORD\"}"), leader)
                .andExpect(jsonPath("$.reactions[0].count").value(1))
                .andExpect(jsonPath("$.reactions[0].mine").value(false));
        perform(post(react).contentType(MediaType.APPLICATION_JSON).content("{\"target\":\"CHAT:" + firstId + "\",\"code\":\"HEART\"}"), leader)
                .andExpect(status().isBadRequest());
        perform(post(react).contentType(MediaType.APPLICATION_JSON).content("{\"target\":\"CHAT:" + firstId + "\",\"code\":\"FIRE\"}"), outsider)
                .andExpect(status().isConflict());
        JsonNode lines = json(perform(get(chat(leader)), leader)).get("messages");
        JsonNode line = null;
        for (JsonNode l : lines) {
            if (l.get("id").asLong() == firstId) {
                line = l;
            }
        }
        assertThat(line).isNotNull();
        assertThat(line.get("reactions").get(0).get("who").get(0).asText()).isEqualTo(mate.name());

        // Forum: quote a post and react to it.
        JsonNode topic = json(perform(post("/api/v1/game/tribes/" + tribeId + "/forum").contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Plano\",\"body\":\"Quem defende o norte, @" + mate.name() + "?\"}"), leader)
                .andExpect(status().is2xxSuccessful()));
        String postId = topic.get("posts").get(0).get("id").asText();
        JsonNode after = json(perform(post("/api/v1/game/forum/" + topic.get("id").asText() + "/posts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Eu!\",\"quoteId\":\"" + postId + "\"}"), mate).andExpect(status().isOk()));
        assertThat(after.get("posts").get(1).get("quote").get("excerpt").asText()).startsWith("Quem defende o norte");
        perform(post(react).contentType(MediaType.APPLICATION_JSON).content("{\"target\":\"FORUM:" + postId + "\",\"code\":\"SHIELD\"}"), mate)
                .andExpect(jsonPath("$.reactions[0].code").value("SHIELD"));
        JsonNode reread = json(perform(get("/api/v1/game/forum/" + topic.get("id").asText()), leader));
        assertThat(reread.get("posts").get(0).get("reactions").get(0).get("count").asInt()).isEqualTo(1);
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
