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
class SearchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void findsPlayersTribesAndVillages() throws Exception {
        Player ana = newPlayer("bsa");
        Player bia = newPlayer("bsb");
        String search = "/api/v1/game/worlds/" + ana.worldId() + "/search";

        // Tribe of bia, found by tag and by name.
        String tag = "B" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String tribeId = json(perform(post("/api/v1/game/worlds/" + bia.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Lobos " + tag + "\",\"tag\":\"" + tag + "\"}"), bia)
                .andExpect(status().isCreated())).get("id").asText();

        JsonNode byName = json(perform(get(search).param("q", bia.name().toUpperCase()), ana).andExpect(status().isOk()));
        assertThat(byName.get("players").get(0).get("id").asText()).isEqualTo(bia.playerId());
        assertThat(byName.get("players").get(0).get("tribeTag").asText()).isEqualTo(tag);
        assertThat(byName.get("players").get(0).get("points").asLong()).isPositive();
        assertThat(byName.get("x").isNull()).isTrue();

        // Names that start with the query come before ones that only contain it.
        JsonNode prefix = json(perform(get(search).param("q", bia.name().substring(0, 5)), ana));
        assertThat(prefix.get("players").get(0).get("name").asText().toLowerCase()).startsWith(bia.name().substring(0, 5).toLowerCase());

        JsonNode byTag = json(perform(get(search).param("q", tag.toLowerCase()), ana));
        assertThat(byTag.get("tribes").get(0).get("id").asText()).isEqualTo(tribeId);
        assertThat(byTag.get("tribes").get(0).get("members").asInt()).isEqualTo(1);
        assertThat(json(perform(get(search).param("q", "Lobos " + tag), ana)).get("tribes").get(0).get("tag").asText()).isEqualTo(tag);

        // The village keeps the player's name: search by it and by its coordinates.
        var village = villageRepository.findById(UUID.fromString(bia.villageId())).orElseThrow();
        JsonNode byVillage = json(perform(get(search).param("q", village.getName()), ana));
        assertThat(byVillage.get("villages").findValuesAsString("id")).contains(bia.villageId());

        for (String q : new String[]{village.getX() + "|" + village.getY(), village.getX() + " " + village.getY(), "(" + village.getX() + "," + village.getY() + ")"}) {
            JsonNode byCoords = json(perform(get(search).param("q", q), ana));
            assertThat(byCoords.get("x").asInt()).isEqualTo(village.getX());
            assertThat(byCoords.get("villages").get(0).get("id").asText()).isEqualTo(bia.villageId());
            assertThat(byCoords.get("villages").get(0).get("playerName").asText()).isEqualTo(bia.name());
            assertThat(byCoords.get("villages").get(0).get("tribeTag").asText()).isEqualTo(tag);
        }

        // Too short or unknown: empty groups; wildcards are taken literally.
        JsonNode shortQuery = json(perform(get(search).param("q", "b"), ana));
        assertThat(shortQuery.get("players")).isEmpty();
        assertThat(json(perform(get(search).param("q", "%%"), ana)).get("tribes")).isEmpty();
        assertThat(json(perform(get(search).param("q", "zzzz-ninguem"), ana)).get("villages")).isEmpty();

        // Needs a player in the world.
        mockMvc.perform(get(search).param("q", "abc")).andExpect(status().isUnauthorized());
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
