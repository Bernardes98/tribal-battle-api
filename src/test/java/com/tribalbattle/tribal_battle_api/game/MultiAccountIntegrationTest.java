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
import org.springframework.test.web.servlet.request.RequestPostProcessor;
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
class MultiAccountIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void oneDeviceCannotRunTwoAccountsInAWorld() throws Exception {
        Player first = newPlayer("mda", "device-shared-1", null);
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String token = register("mdb", suffix);
        String join = "/api/v1/game/worlds/" + first.worldId() + "/join";
        mockMvc.perform(post(join).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).header("X-Device-Id", "device-shared-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"playerName\":\"mdb" + suffix + "\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MULTI_ACCOUNT"));

        // From another device the account can join, but it stays linked to the first one.
        JsonNode second = objectMapper.readTree(mockMvc.perform(post(join).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-Device-Id", "device-other-2").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"mdb" + suffix + "\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        String secondVillage = second.get("villages").get(0).get("id").asText();
        mockMvc.perform(post("/api/v1/game/villages/" + secondVillage + "/market/transports")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetVillageId\":\"" + first.villageId() + "\",\"wood\":100,\"stone\":0,\"iron\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MULTI_ACCOUNT_LINKED"));

        // An unrelated player is not affected.
        Player stranger = newPlayer("mdx", "device-stranger-3", "198.51.100.77");
        String code = json(perform(post("/api/v1/game/villages/" + stranger.villageId() + "/market/transports")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + first.villageId() + "\",\"wood\":100,\"stone\":0,\"iron\":0}"), stranger))
                .path("code").asText();
        assertThat(code).isNotEqualTo("MULTI_ACCOUNT_LINKED");
    }

    @Test
    void accountsOnTheSameNetworkCannotHelpEachOther() throws Exception {
        Player one = newPlayer("mna", null, "203.0.113.9");
        Player two = newPlayer("mnb", null, "203.0.113.9");
        perform(post("/api/v1/game/villages/" + two.villageId() + "/commands").with(ip("203.0.113.9"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + one.villageId() + "\",\"type\":\"SUPPORT\",\"units\":{\"SPEARMAN\":1}}"), two)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MULTI_ACCOUNT_LINKED"));
    }

    @Test
    void aSitterAndTheAccountItSitsAreLinked() throws Exception {
        Player owner = newPlayer("msa", "device-ms-1", null);
        Player sitter = newPlayer("msb", "device-ms-2", null);
        perform(put("/api/v1/game/worlds/" + owner.worldId() + "/sitter").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + sitter.name() + "\"}"), owner).andExpect(status().isOk());
        perform(post("/api/v1/game/villages/" + owner.villageId() + "/market/transports").header("X-Sit-As", owner.playerId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + sitter.villageId() + "\",\"wood\":100,\"stone\":0,\"iron\":0}"), sitter)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MULTI_ACCOUNT_LINKED"));
    }

    private static RequestPostProcessor ip(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private String register(String prefix, String suffix) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + prefix + "\",\"email\":\"" + prefix + "-" + suffix + "@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private Player newPlayer(String prefix, String device, String address) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String token = register(prefix, suffix);
        String worldId = objectMapper.readTree(mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andReturn().getResponse().getContentAsString()).get(0).get("id").asText();
        String name = prefix + suffix;
        MockHttpServletRequestBuilder join = post("/api/v1/game/worlds/" + worldId + "/join")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + name + "\"}");
        if (device != null) {
            join = join.header("X-Device-Id", device);
        }
        if (address != null) {
            join = join.with(ip(address));
        }
        JsonNode player = objectMapper.readTree(mockMvc.perform(join)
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
