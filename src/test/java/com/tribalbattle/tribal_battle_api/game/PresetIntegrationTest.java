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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class PresetIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void playersSaveRenameAndDeleteTroopPresets() throws Exception {
        Player me = newPlayer("predef");
        Player other = newPlayer("outro");

        perform(get(presets(me)), me).andExpect(status().isOk())
                .andExpect(jsonPath("$.presets").isEmpty())
                .andExpect(jsonPath("$.max").value(20));

        save(me, "  Saque   leve ", "{\"RIDER\":20,\"SCOUT\":1,\"LANCER\":0}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.presets[0].name").value("Saque leve"))
                .andExpect(jsonPath("$.presets[0].units.RIDER").value(20))
                .andExpect(jsonPath("$.presets[0].units.SCOUT").value(1))
                .andExpect(jsonPath("$.presets[0].units.LANCER").doesNotExist());
        JsonNode list = json(save(me, "Ataque com aríetes", "{\"SWORDSMAN\":100,\"RAM\":10,\"HERO\":1}").andExpect(status().isCreated()));
        // Sorted by name, accents ignored.
        assertThat(list.get("presets").get(0).get("name").asText()).isEqualTo("Ataque com aríetes");
        String raidId = list.get("presets").get(1).get("id").asText();

        save(me, "saque LEVE", "{\"RIDER\":5}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRESET_NAME_TAKEN"));
        save(me, "   ", "{\"RIDER\":5}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRESET_BAD_NAME"));
        save(me, "x".repeat(31), "{\"RIDER\":5}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRESET_BAD_NAME"));
        save(me, "Vazio", "{\"RIDER\":0}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PRESET_EMPTY"));
        save(me, "Dragões", "{\"DRAGON\":5}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("UNKNOWN_UNIT"));
        save(me, "Negativo", "{\"RIDER\":-1}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMAND_INVALID_AMOUNT"));
        save(me, "Demais", "{\"RIDER\":100001}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMAND_INVALID_AMOUNT"));

        // Rename and change troops; keeping its own name in another case is fine.
        perform(put(presets(me) + "/" + raidId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Saque Leve\",\"units\":{\"RIDER\":30}}"), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.presets[1].name").value("Saque Leve"))
                .andExpect(jsonPath("$.presets[1].units.RIDER").value(30))
                .andExpect(jsonPath("$.presets[1].units.SCOUT").doesNotExist());

        // Another player sees none of them and cannot touch them.
        perform(get(presets(other)), other).andExpect(jsonPath("$.presets").isEmpty());
        perform(put(presets(other) + "/" + raidId).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Meu\",\"units\":{\"RIDER\":1}}"), other)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PRESET_NOT_FOUND"));
        perform(delete(presets(other) + "/" + raidId), other).andExpect(status().isNotFound());

        perform(delete(presets(me) + "/" + raidId), me).andExpect(status().isOk())
                .andExpect(jsonPath("$.presets.length()").value(1));

        // Up to 20.
        for (int i = 2; i <= 20; i++) {
            save(me, "Grupo " + i, "{\"LANCER\":" + i + "}").andExpect(status().isCreated());
        }
        save(me, "Grupo 21", "{\"LANCER\":1}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRESET_LIMIT"));
    }

    private String presets(Player p) {
        return "/api/v1/game/worlds/" + p.worldId() + "/presets";
    }

    private ResultActions save(Player p, String name, String units) throws Exception {
        return perform(post(presets(p)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"units\":" + units + "}"), p);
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
