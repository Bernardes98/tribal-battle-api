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
class AdminModerationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void onlyAdministratorsOpenThePanel() throws Exception {
        Player player = newPlayer("adp", null, null);
        perform(get("/api/v1/admin/overview"), player)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ADMIN_ONLY"));
        assertThat(json(perform(get("/api/v1/auth/me"), player)).get("admin").asBoolean()).isFalse();
        String admin = admin();
        assertThat(json(mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))).get("admin").asBoolean()).isTrue();
        JsonNode overview = json(mockMvc.perform(get("/api/v1/admin/overview").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk()));
        assertThat(overview.get("users").asLong()).isPositive();
        assertThat(overview.get("worlds").size()).isPositive();
    }

    @Test
    void aBannedAccountCannotPlayUntilTheBanIsLifted() throws Exception {
        String admin = admin();
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String email = "adb-" + suffix + "@example.com";
        String token = register("adb", suffix);
        JsonNode found = json(asAdmin(get("/api/v1/admin/users").param("q", "adb-" + suffix), admin));
        assertThat(found.size()).isEqualTo(1);
        String userId = found.get(0).get("id").asText();

        JsonNode banned = json(asAdmin(post("/api/v1/admin/users/" + userId + "/ban").contentType(MediaType.APPLICATION_JSON)
                .content("{\"days\":3,\"reason\":\"Ofensas no chat\"}"), admin).andExpect(status().isOk()));
        assertThat(banned.get("bannedUntil").isNull()).isFalse();
        mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        String login = "{\"email\":\"" + email + "\",\"password\":\"password123\"}";
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(login))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_BANNED"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Ofensas no chat")));

        asAdmin(delete("/api/v1/admin/users/" + userId + "/ban"), admin).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(login))
                .andExpect(status().isOk());

        String adminId = json(mockMvc.perform(get("/api/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))).get("id").asText();
        asAdmin(post("/api/v1/admin/users/" + adminId + "/ban").contentType(MediaType.APPLICATION_JSON).content("{}"), admin)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADMIN_BAN_ADMIN"));
    }

    @Test
    void thePanelShowsAccountsOnTheSameNetwork() throws Exception {
        Player one = newPlayer("adl", null, "198.18.4.20");
        Player two = newPlayer("adm", null, "198.18.4.20");
        JsonNode links = json(asAdmin(get("/api/v1/admin/worlds/" + one.worldId() + "/links"), admin()).andExpect(status().isOk()));
        boolean found = false;
        for (JsonNode group : links.get("groups")) {
            String names = group.get("players").toString();
            if (names.contains(one.name()) && names.contains(two.name())) {
                assertThat(group.get("reasons").toString()).contains("Mesma rede");
                found = true;
            }
        }
        assertThat(found).isTrue();
    }

    @Test
    void administratorsOpenAndCloseWorlds() throws Exception {
        String admin = admin();
        asAdmin(post("/api/v1/admin/worlds").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"), admin)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ADMIN_WORLD_NAME"));
        JsonNode world = json(asAdmin(post("/api/v1/admin/worlds").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Mundo Relâmpago\",\"speed\":2,\"unitSpeed\":1.5,\"size\":500}"), admin)
                .andExpect(status().isCreated()));
        String worldId = world.get("id").asText();
        assertThat(world.get("slug").asText()).startsWith("mundo-rel-mpago-");
        Player player = newPlayer("adw", null, null);
        assertThat(json(perform(get("/api/v1/game/worlds"), player)).toString()).contains("Mundo Relâmpago");
        perform(post("/api/v1/game/worlds/" + worldId + "/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + player.name() + "\"}"), player).andExpect(status().isCreated());

        asAdmin(post("/api/v1/admin/worlds/" + worldId + "/end"), admin).andExpect(status().isOk());
        asAdmin(post("/api/v1/admin/worlds/" + worldId + "/end"), admin).andExpect(status().isConflict());
        Player late = newPlayer("adz", null, null);
        perform(post("/api/v1/game/worlds/" + worldId + "/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + late.name() + "\"}"), late)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Este mundo foi encerrado pela administração."));
        boolean inHall = false;
        for (JsonNode entry : json(perform(get("/api/v1/game/hall-of-fame"), late)).get("worlds")) {
            if (entry.get("worldId").asText().equals(worldId)) {
                assertThat(entry.get("winner").isNull()).isTrue();
                inHall = true;
            }
        }
        assertThat(inHall).isTrue();
    }

    @Test
    void reportsReachTheAdministratorsWhoCanRemoveTheTextAndBan() throws Exception {
        String admin = admin();
        Player rude = newPlayer("adr", null, null);
        Player victim = newPlayer("adv", null, null);
        try {
            asAdmin(put("/api/v1/admin/words").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"words\":[\"Bobão\",\"\",\"tolo\"]}"), admin).andExpect(status().isOk());
            asAdmin(put("/api/v1/admin/words").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"words\":[\"dois termos\"]}"), admin).andExpect(status().isBadRequest());

            JsonNode thread = json(perform(post("/api/v1/game/worlds/" + rude.worldId() + "/messages")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"to\":[\"" + victim.name() + "\"],\"subject\":\"Oi\",\"body\":\"Seu BOBAO, tolos e tolo!\"}"), rude)
                    .andExpect(status().isCreated()));
            JsonNode message = thread.get("messages").get(0);
            assertThat(message.get("body").asText()).isEqualTo("Seu *****, tolos e ****!");
            String messageId = message.get("id").asText();

            String report = "{\"kind\":\"MESSAGE\",\"contentId\":\"" + messageId + "\",\"reason\":\"OFFENSE\",\"details\":\"Me xingou\"}";
            perform(post("/api/v1/game/worlds/" + rude.worldId() + "/abuse-reports").contentType(MediaType.APPLICATION_JSON)
                    .content(report), rude).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("ABUSE_SELF"));
            Player outsider = newPlayer("ado", null, null);
            perform(post("/api/v1/game/worlds/" + rude.worldId() + "/abuse-reports").contentType(MediaType.APPLICATION_JSON)
                    .content(report), outsider).andExpect(status().isNotFound());
            perform(post("/api/v1/game/worlds/" + rude.worldId() + "/abuse-reports").contentType(MediaType.APPLICATION_JSON)
                    .content(report), victim).andExpect(status().isCreated());
            perform(post("/api/v1/game/worlds/" + rude.worldId() + "/abuse-reports").contentType(MediaType.APPLICATION_JSON)
                    .content(report), victim).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ABUSE_DUPLICATE"));
            perform(post("/api/v1/game/worlds/" + rude.worldId() + "/abuse-reports").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"kind\":\"PROFILE\",\"contentId\":\"" + rude.playerId() + "\",\"reason\":\"SPAM\"}"), victim)
                    .andExpect(status().isCreated());

            JsonNode open = json(asAdmin(get("/api/v1/admin/reports"), admin));
            JsonNode mine = null;
            for (JsonNode r : open) {
                if (r.get("kind").asText().equals("MESSAGE") && r.get("target").get("name").asText().equals(rude.name())) {
                    mine = r;
                }
            }
            assertThat(mine).isNotNull();
            assertThat(mine.get("excerpt").asText()).isEqualTo("Seu *****, tolos e ****!");
            assertThat(mine.get("reporter").get("name").asText()).isEqualTo(victim.name());
            assertThat(mine.get("target").get("reportsAgainst").asLong()).isEqualTo(2);

            JsonNode resolved = json(asAdmin(post("/api/v1/admin/reports/" + mine.get("id").asText() + "/resolve")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"action\":\"RESOLVE\",\"removeContent\":true,\"banDays\":1,\"note\":\"Primeira vez\"}"), admin)
                    .andExpect(status().isOk()));
            assertThat(resolved.get("status").asText()).isEqualTo("RESOLVED");
            assertThat(resolved.get("resolution").asText()).contains("conteúdo removido").contains("suspensa por 1 dia.").contains("Primeira vez");
            JsonNode after = json(perform(get("/api/v1/game/messages/" + thread.get("id").asText()), victim));
            assertThat(after.get("messages").get(0).get("body").asText()).isEqualTo("[removido pela moderação]");
            mockMvc.perform(get("/api/v1/game/worlds").header(HttpHeaders.AUTHORIZATION, "Bearer " + rude.token()))
                    .andExpect(status().isUnauthorized());
            JsonNode closed = json(asAdmin(get("/api/v1/admin/reports").param("status", "CLOSED"), admin));
            assertThat(closed.toString()).contains(mine.get("id").asText());
        } finally {
            asAdmin(put("/api/v1/admin/words").contentType(MediaType.APPLICATION_JSON).content("{\"words\":[]}"), admin)
                    .andExpect(status().isOk());
        }
    }

    private String admin() throws Exception {
        String body = "{\"email\":\"admin-boss@example.com\",\"password\":\"password123\"}";
        var login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body)).andReturn().getResponse();
        if (login.getStatus() == 200) {
            return objectMapper.readTree(login.getContentAsString()).get("token").asText();
        }
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Chefe\",\"email\":\"admin-boss@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private ResultActions asAdmin(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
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
