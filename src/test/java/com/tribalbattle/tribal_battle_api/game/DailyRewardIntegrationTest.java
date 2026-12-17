package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.DailyReward;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class DailyRewardIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GamePlayerRepository playerRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void oneChestADayWithAGrowingStreak() throws Exception {
        Player p = newPlayer("daily");
        perform(get("/api/v1/game/worlds/" + p.worldId() + "/daily"), p)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.day").value(1))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.claimedDays").value(0))
                .andExpect(jsonPath("$.week.length()").value(7))
                .andExpect(jsonPath("$.week[6].coins").value(1));

        long woodBefore = Math.round(village(p).getWood());
        claim(p).andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.claimedDays").value(1));
        assertThat(Math.round(village(p).getWood())).isEqualTo(Math.min(1000, woodBefore + 300));

        claim(p).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DAILY_ALREADY_CLAIMED"));

        clock.advance(Duration.ofDays(1));
        perform(get("/api/v1/game/worlds/" + p.worldId() + "/daily"), p)
                .andExpect(jsonPath("$.day").value(2))
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.claimedDays").value(1));
        claim(p).andExpect(status().isOk()).andExpect(jsonPath("$.day").value(2));

        // Skipping a day starts the week again.
        clock.advance(Duration.ofDays(2));
        perform(get("/api/v1/game/worlds/" + p.worldId() + "/daily"), p)
                .andExpect(jsonPath("$.day").value(1))
                .andExpect(jsonPath("$.claimedDays").value(0));
    }

    @Test
    void daySevenAddsAGoldCoin() throws Exception {
        Player p = newPlayer("weekly");
        GamePlayer player = playerRepository.findById(UUID.fromString(p.playerId())).orElseThrow();
        player.setDailyStreak(6);
        player.setDailyClaimedOn(DailyReward.today(clock.instant()).minusDays(1));
        playerRepository.save(player);

        int coinsBefore = village(p).coinCount();
        claim(p).andExpect(status().isOk()).andExpect(jsonPath("$.day").value(7));
        assertThat(village(p).coinCount()).isEqualTo(coinsBefore + 1);

        clock.advance(Duration.ofDays(1));
        perform(get("/api/v1/game/worlds/" + p.worldId() + "/daily"), p).andExpect(jsonPath("$.day").value(1));
    }

    @Test
    void onlyTheOwnerOpensTheChest() throws Exception {
        Player owner = newPlayer("owner");
        Player other = newPlayer("thief");
        perform(post("/api/v1/game/villages/" + owner.villageId() + "/daily/claim"), other)
                .andExpect(status().isNotFound());
    }

    private GameVillage village(Player p) {
        return villageRepository.findById(UUID.fromString(p.villageId())).orElseThrow();
    }

    private ResultActions claim(Player p) throws Exception {
        return perform(post("/api/v1/game/villages/" + p.villageId() + "/daily/claim").contentType(MediaType.APPLICATION_JSON), p);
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
