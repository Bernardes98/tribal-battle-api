package com.tribalbattle.tribal_battle_api.game;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class ClientErrorIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void browserErrorsAreGroupedForTheAdministration() throws Exception {
        String admin = admin();
        String player = register("cerr");
        String marker = "Marcador" + UUID.randomUUID().toString().substring(0, 6);
        String stack = "TypeError: x is undefined\n    at renderVillage (https://jogo.example/assets/index-AbCd1234.js:1:%d)\n    at main";

        // The same bug twice (other ids, other build), once signed in: one entry, counted twice.
        report(null, "{\"message\":\"Cannot read village 1a2b3c4d-1111-2222-3333-444455556666 " + marker + "\",\"stack\":\"" + String.format(stack, 1234).replace("\n", "\\n")
                + "\",\"url\":\"https://jogo.example/aldeia/x?token=secreto\",\"release\":\"2026-12-19\",\"kind\":\"error\"}");
        report(player, "{\"message\":\"Cannot read village 9f9f9f9f-1111-2222-3333-444455556666 " + marker + "\",\"stack\":\"" + String.format(stack, 98765).replace("index-AbCd1234", "index-ZzYy9876").replace("\n", "\\n")
                + "\",\"url\":\"https://jogo.example/aldeia/y\",\"release\":\"2026-12-20\",\"kind\":\"error\"}");
        // Noise from browser extensions is left out.
        report(player, "{\"message\":\"boom " + marker + "\",\"stack\":\"at chrome-extension://abc/x.js:1:1\",\"kind\":\"error\"}");

        mockMvc.perform(get("/api/v1/admin/client-errors").header(HttpHeaders.AUTHORIZATION, "Bearer " + player)).andExpect(status().isForbidden());
        JsonNode open = mine(admin, false, marker);
        assertThat(open).hasSize(1);
        JsonNode error = open.get(0);
        assertThat(error.get("occurrences").asLong()).isEqualTo(2);
        assertThat(error.get("affectedUsers").asInt()).isEqualTo(1);
        assertThat(error.get("url").asText()).isEqualTo("https://jogo.example/aldeia/y");
        assertThat(error.get("release").asText()).isEqualTo("2026-12-20");
        assertThat(json(mockMvc.perform(get("/api/v1/admin/overview").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)))
                .get("clientErrors").asLong()).isGreaterThanOrEqualTo(1);

        // Marked as fixed, then it happens again: back on the list.
        String id = error.get("id").asText();
        mockMvc.perform(post("/api/v1/admin/client-errors/" + id + "/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + admin))
                .andExpect(status().isOk());
        assertThat(mine(admin, false, marker)).isEmpty();
        assertThat(mine(admin, true, marker)).hasSize(1);
        report(null, "{\"message\":\"Cannot read village 1a2b3c4d-1111-2222-3333-444455556666 " + marker + "\",\"stack\":\"" + String.format(stack, 1).replace("\n", "\\n") + "\"}");
        assertThat(mine(admin, false, marker).get(0).get("occurrences").asLong()).isEqualTo(3);
    }

    private void report(String token, String body) throws Exception {
        var request = post("/api/v1/client-errors").contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        mockMvc.perform(request).andExpect(status().isNoContent());
    }

    private JsonNode mine(String admin, boolean resolved, String marker) throws Exception {
        JsonNode all = json(mockMvc.perform(get("/api/v1/admin/client-errors").param("resolved", String.valueOf(resolved))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin)).andExpect(status().isOk()));
        var list = objectMapper.createArrayNode();
        all.forEach(e -> {
            if (e.get("message").asText().contains(marker)) {
                list.add(e);
            }
        });
        return list;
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

    private String register(String prefix) throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"" + prefix + "\",\"email\":\"" + prefix + "-" + suffix + "@example.com\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private JsonNode json(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
