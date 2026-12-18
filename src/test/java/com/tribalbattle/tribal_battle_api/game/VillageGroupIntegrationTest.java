package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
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
class VillageGroupIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void playersGroupTheirVillages() throws Exception {
        Player me = newPlayer("grupo");
        Player other = newPlayer("vizinho");
        // A second village of mine, taken from the barbarians.
        GameVillage second = villageRepository.findAll().stream()
                .filter(v -> v.getPlayerId() == null && v.getWorldId().toString().equals(me.worldId()))
                .findFirst().orElseThrow();
        second.setPlayerId(UUID.fromString(me.playerId()));
        villageRepository.save(second);

        perform(get(groups(me)), me).andExpect(status().isOk())
                .andExpect(jsonPath("$.groups").isEmpty())
                .andExpect(jsonPath("$.max").value(20))
                .andExpect(jsonPath("$.colors.length()").value(10));

        String body = "{\"name\":\"  Ofensivas \",\"color\":\"#E8483B\",\"villageIds\":[\"" + second.getId() + "\",\"" + me.villageId() + "\"]}";
        JsonNode list = json(perform(post(groups(me)).contentType(MediaType.APPLICATION_JSON).content(body), me).andExpect(status().isCreated()));
        JsonNode attack = list.get("groups").get(0);
        assertThat(attack.get("name").asText()).isEqualTo("Ofensivas");
        assertThat(attack.get("color").asText()).isEqualTo("#e8483b");
        assertThat(attack.get("villageIds").valueStream().map(JsonNode::asText).toList())
                .containsExactlyInAnyOrder(me.villageId(), second.getId().toString());
        String id = attack.get("id").asText();

        create(me, "{\"name\":\"ofensivas\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_NAME_TAKEN"));
        create(me, "{\"name\":\" \"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GROUP_BAD_NAME"));
        create(me, "{\"name\":\"Cor\",\"color\":\"#123456\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GROUP_BAD_COLOR"));
        create(me, "{\"name\":\"Alheia\",\"villageIds\":[\"" + other.villageId() + "\"]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("GROUP_NOT_YOUR_VILLAGE"));
        // Default colour, no villages, sorted by name.
        create(me, "{\"name\":\"Defesa\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.groups[0].name").value("Defesa"))
                .andExpect(jsonPath("$.groups[0].villageIds").isEmpty());

        // Replace the villages and recolour; the name stays.
        perform(put(groups(me) + "/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"color\":\"#3d8fe0\",\"villageIds\":[\"" + second.getId() + "\"]}"), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].name").value("Ofensivas"))
                .andExpect(jsonPath("$.groups[1].color").value("#3d8fe0"))
                .andExpect(jsonPath("$.groups[1].villageIds.length()").value(1));

        // A lost village drops out of the group.
        GameVillage lost = villageRepository.findById(second.getId()).orElseThrow();
        lost.setPlayerId(UUID.fromString(other.playerId()));
        villageRepository.save(lost);
        perform(get(groups(me)), me).andExpect(jsonPath("$.groups[1].villageIds").isEmpty());

        // Others can't see or touch them.
        perform(get(groups(other)), other).andExpect(jsonPath("$.groups").isEmpty());
        perform(delete(groups(other) + "/" + id), other).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));

        perform(delete(groups(me) + "/" + id), me).andExpect(status().isOk()).andExpect(jsonPath("$.groups.length()").value(1));
        for (int i = 2; i <= 20; i++) {
            create(me, "{\"name\":\"G" + i + "\"}").andExpect(status().isCreated());
        }
        create(me, "{\"name\":\"G21\"}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_LIMIT"));
    }

    private String groups(Player p) {
        return "/api/v1/game/worlds/" + p.worldId() + "/village-groups";
    }

    private ResultActions create(Player p, String body) throws Exception {
        return perform(post(groups(p)).contentType(MediaType.APPLICATION_JSON).content(body), p);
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
