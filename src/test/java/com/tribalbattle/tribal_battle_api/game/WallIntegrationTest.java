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
class WallIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository villageRepository;

    @Autowired
    private com.tribalbattle.tribal_battle_api.game.repository.GamePlayerAchievementRepository achievementRepository;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void featuredMedalsAndWall() throws Exception {
        Player ana = newPlayer("wla");
        Player bia = newPlayer("wlb");
        String profile = "/api/v1/game/worlds/" + ana.worldId() + "/profile";

        // Featuring a medal not won yet is refused; a won one shows on the public profile.
        perform(put(profile).contentType(MediaType.APPLICATION_JSON).content("{\"featured\":[\"FIRST_RAID\"]}"), ana)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PROFILE_FEATURED"));
        achievementRepository.save(com.tribalbattle.tribal_battle_api.game.entity.GamePlayerAchievement.builder()
                .playerId(UUID.fromString(ana.playerId())).code("FIRST_RAID").unlockedAt(clock.instant()).seen(true).build());
        perform(put(profile).contentType(MediaType.APPLICATION_JSON)
                .content("{\"featured\":[\"FIRST_RAID\"],\"motto\":\"Sempre em frente\"}"), ana)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.featured[0]").value("FIRST_RAID"))
                .andExpect(jsonPath("$.wallOpen").value(true));
        perform(put(profile).contentType(MediaType.APPLICATION_JSON).content("{\"featured\":[\"A\",\"B\",\"C\",\"D\"]}"), ana)
                .andExpect(status().isBadRequest());
        perform(get("/api/v1/game/players/" + ana.playerId()), bia)
                .andExpect(jsonPath("$.featured[0]").value("FIRST_RAID"))
                .andExpect(jsonPath("$.motto").value("Sempre em frente"));

        // Bia writes on Ana's wall; too fast a second time.
        String wall = "/api/v1/game/players/" + ana.playerId() + "/wall";
        perform(post(wall).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"Boa sorte, vizinha!\"}"), bia)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts[0].text").value("Boa sorte, vizinha!"))
                .andExpect(jsonPath("$.posts[0].authorName").value(bia.name()))
                .andExpect(jsonPath("$.posts[0].canDelete").value(true));
        perform(post(wall).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"de novo\"}"), bia)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WALL_TOO_FAST"));
        perform(post(wall).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"   \"}"), bia)
                .andExpect(status().isBadRequest());
        JsonNode seen = json(perform(get(wall), ana).andExpect(status().isOk()));
        assertThat(seen.get("posts")).hasSize(1);
        String postId = seen.get("posts").get(0).get("id").asText();
        assertThat(seen.get("posts").get(0).get("canDelete").asBoolean()).isTrue();

        // A third player can read but not delete it.
        Player caio = newPlayer("wlc");
        perform(get(wall), caio).andExpect(jsonPath("$.posts[0].canDelete").value(false));
        perform(delete(wall + "/" + postId), caio).andExpect(status().isConflict());

        // Blocked players cannot write.
        perform(post("/api/v1/game/worlds/" + ana.worldId() + "/blocks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + caio.name() + "\"}"), ana).andExpect(status().is2xxSuccessful());
        perform(post(wall).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"oi\"}"), caio)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WALL_BLOCKED"));

        // Closing the wall hides it and stops new messages.
        perform(put(profile).contentType(MediaType.APPLICATION_JSON).content("{\"wallOpen\":false}"), ana)
                .andExpect(jsonPath("$.wallOpen").value(false));
        clock.advance(java.time.Duration.ofMinutes(1));
        perform(get(wall), bia).andExpect(jsonPath("$.open").value(false)).andExpect(jsonPath("$.posts").isEmpty());
        perform(post(wall).contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"oi\"}"), bia)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WALL_CLOSED"));

        // Reopened, the owner deletes the message.
        perform(put(profile).contentType(MediaType.APPLICATION_JSON).content("{\"wallOpen\":true}"), ana);
        perform(delete(wall + "/" + postId), ana).andExpect(status().isOk()).andExpect(jsonPath("$.posts").isEmpty());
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
