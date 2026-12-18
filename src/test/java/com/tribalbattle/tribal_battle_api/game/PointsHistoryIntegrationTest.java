package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerFeat;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerPointsDay;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerPointsDayRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.service.PointsHistoryService;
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
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class PointsHistoryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private PointsHistoryService history;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GamePlayerPointsDayRepository dayRepository;

    @Autowired
    private GamePlayerFeatRepository featRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void profileShowsDailyPointsAndBattleTotals() throws Exception {
        Player me = newPlayer("hist");
        Player viewer = newPlayer("olhar");
        UUID playerId = UUID.fromString(me.playerId());

        JsonNode fresh = profile(me, viewer);
        int start = fresh.get("points").asInt();
        assertThat(fresh.get("history")).hasSize(1);
        assertThat(fresh.get("history").get(0).get("points").asInt()).isEqualTo(start);
        assertThat(fresh.get("history").get(0).get("villages").asInt()).isEqualTo(1);
        assertThat(fresh.get("battle").get("attack").asLong()).isZero();

        // Yesterday's snapshot, then the village grows a day later.
        LocalDate day1 = PointsHistoryService.dayOf(clock.instant());
        assertThat(history.snapshot(clock.instant())).isGreaterThanOrEqualTo(2);
        assertThat(history.snapshot(clock.instant())).isGreaterThanOrEqualTo(2); // same day: updated, not duplicated
        assertThat(dayRepository.findAllByPlayerIdAndDayGreaterThanEqualOrderByDayAsc(playerId, day1)).hasSize(1);
        clock.advance(Duration.ofDays(1));
        GameVillage village = villageRepository.findById(UUID.fromString(me.villageId())).orElseThrow();
        village.setPoints(village.getPoints() + 75);
        villageRepository.save(village);
        // A row too old for the chart.
        dayRepository.save(GamePlayerPointsDay.builder().playerId(playerId).day(day1.minusDays(40)).points(1).villages(1).build());
        featRepository.save(GamePlayerFeat.builder().worldId(UUID.fromString(me.worldId())).playerId(playerId)
                .weekStart(day1.minusDays(3)).attack(120L).defense(30L).loot(900L).conquests(1).build());
        featRepository.save(GamePlayerFeat.builder().worldId(UUID.fromString(me.worldId())).playerId(playerId)
                .weekStart(day1.plusDays(4)).attack(80L).build());

        JsonNode later = profile(me, viewer);
        JsonNode days = later.get("history");
        assertThat(days).hasSize(2);
        assertThat(days.get(0).get("day").asText()).isEqualTo(day1.toString());
        assertThat(days.get(0).get("points").asInt()).isEqualTo(start);
        assertThat(days.get(1).get("day").asText()).isEqualTo(day1.plusDays(1).toString());
        assertThat(days.get(1).get("points").asInt()).isEqualTo(start + 75);
        assertThat(later.get("battle").get("attack").asLong()).isEqualTo(200);
        assertThat(later.get("battle").get("defense").asLong()).isEqualTo(30);
        assertThat(later.get("battle").get("loot").asLong()).isEqualTo(900);
        assertThat(later.get("battle").get("conquests").asLong()).isEqualTo(1);
    }

    private JsonNode profile(Player target, Player viewer) throws Exception {
        return json(perform(get("/api/v1/game/players/" + target.playerId()), viewer).andExpect(status().isOk()));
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
