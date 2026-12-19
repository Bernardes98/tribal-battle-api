package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.realtime.RealtimeHub;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The event stream: who hears what, and nobody else. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class RealtimeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private RealtimeHub hub;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void streamNeedsAnAccount() throws Exception {
        mockMvc.perform(get("/api/v1/realtime")).andExpect(status().isUnauthorized());
    }

    @Test
    void tribeChatAndMessagesReachOnlyTheirPlayers() throws Exception {
        Player leader = newPlayer("rtchefe");
        Player mate = newPlayer("rtcolega");
        Player outsider = newPlayer("rtfora");
        String tribeId = json(perform(post("/api/v1/game/worlds/" + leader.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Tempo " + leader.name() + "\",\"tag\":\"R" + leader.name().substring(7, 11) + "\"}"), leader)
                .andExpect(status().isCreated())).get("id").asText();
        String inviteId = json(perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + mate.name() + "\"}"), leader)).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), mate).andExpect(status().isOk());

        int before = hub.openStreams();
        MockHttpServletResponse mateStream = open(mate);
        MockHttpServletResponse outsiderStream = open(outsider);
        assertThat(hub.openStreams()).isEqualTo(before + 2);
        assertThat(mateStream.getContentType()).startsWith(MediaType.TEXT_EVENT_STREAM_VALUE);
        assertThat(mateStream.getHeader("X-Accel-Buffering")).isEqualTo("no");
        assertThat(mateStream.getContentAsString()).contains("event:hello");

        clock.advance(Duration.ofSeconds(3));
        perform(post(chat(leader)).contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"oi\"}"), leader)
                .andExpect(status().isCreated());
        assertThat(mateStream.getContentAsString()).contains("event:chat").contains(tribeId);
        assertThat(outsiderStream.getContentAsString()).doesNotContain("event:chat");

        perform(post("/api/v1/game/worlds/" + leader.worldId() + "/messages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"to\":[\"" + outsider.name() + "\"],\"subject\":\"Oi\",\"body\":\"Paz?\"}"), leader)
                .andExpect(status().isCreated());
        assertThat(outsiderStream.getContentAsString()).contains("event:message");
        assertThat(mateStream.getContentAsString()).doesNotContain("event:message");
    }

    private MockHttpServletResponse open(Player player) throws Exception {
        MvcResult result = perform(get("/api/v1/realtime").accept(MediaType.TEXT_EVENT_STREAM), player)
                .andExpect(request().asyncStarted())
                .andReturn();
        return result.getResponse();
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
