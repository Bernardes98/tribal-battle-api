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

import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerFeat;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.service.FeatRecorder;
import com.tribalbattle.tribal_battle_api.game.service.WeeklyAwardService;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class WeeklyAwardIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GamePlayerFeatRepository featRepository;

    @Autowired
    private WeeklyAwardService weeklyAwards;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void finishedWeeksPayThePodiumOnce() throws Exception {
        Player a = newPlayer("ouro");
        Player b = newPlayer("prata");
        Player c = newPlayer("bronze");
        Player d = newPlayer("quarto");
        java.time.LocalDate lastWeek = FeatRecorder.weekOf(clock.instant()).minusWeeks(1);
        UUID world = UUID.fromString(a.worldId());
        // Other tests may have left feats in that week of the shared world: keep them out of the way.
        featRepository.findAllByWorldIdAndWeekStart(world, lastWeek).forEach(featRepository::delete);
        feat(a, lastWeek, 9_000_000, 0);
        feat(b, lastWeek, 8_000_000, 0);
        feat(c, lastWeek, 7_000_000, 0);
        feat(d, lastWeek, 6_000_000, 9_000_000);
        // This week's feats wait for the week to end.
        feat(d, FeatRecorder.weekOf(clock.instant()), 99_000_000, 0);
        String base = "/api/v1/game/worlds/" + a.worldId() + "/weekly-awards";

        JsonNode before = json(perform(get(base), a).andExpect(status().isOk()));
        assertThat(before.get("pending").size()).isZero();
        assertThat(before.get("prizes").toString()).isEqualTo("[4000,2500,1500]");

        int awarded = weeklyAwards.run(clock.instant());
        assertThat(awarded).isGreaterThanOrEqualTo(4);
        assertThat(weeklyAwards.run(clock.instant())).isZero();

        JsonNode mine = json(perform(get(base), a));
        assertThat(mine.get("lastWeek").asText()).isEqualTo(lastWeek.toString());
        assertThat(mine.get("pending").size()).isEqualTo(1);
        JsonNode prize = mine.get("pending").get(0);
        assertThat(prize.get("category").asText()).isEqualTo("ATTACK");
        assertThat(prize.get("place").asInt()).isEqualTo(1);
        assertThat(prize.get("prize").get("wood").asLong()).isEqualTo(4000);
        JsonNode winners = mine.get("winners");
        assertThat(winners.get(0).get("playerId").asText()).isEqualTo(a.playerId());
        assertThat(winners.get(0).get("me").asBoolean()).isTrue();
        assertThat(winners.get(2).get("playerId").asText()).isEqualTo(c.playerId());
        // d was 4th in attack (no prize) but 1st in loot.
        JsonNode dAwards = json(perform(get(base), d));
        assertThat(dAwards.get("pending").size()).isEqualTo(1);
        assertThat(dAwards.get("pending").get(0).get("category").asText()).isEqualTo("LOOT");

        // Claim into a village, up to the warehouse; only once, only your own.
        var village = villageRepository.findById(UUID.fromString(a.villageId())).orElseThrow();
        village.setWood(0.0);
        villageRepository.saveAndFlush(village);
        String claim = base + "/" + prize.get("id").asText() + "/claim";
        perform(post(claim).contentType(MediaType.APPLICATION_JSON).content("{\"villageId\":\"" + d.villageId() + "\"}"), d)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("AWARD_NOT_FOUND"));
        perform(post(claim).contentType(MediaType.APPLICATION_JSON).content("{\"villageId\":\"" + d.villageId() + "\"}"), a)
                .andExpect(status().isNotFound());
        JsonNode after = json(perform(post(claim).contentType(MediaType.APPLICATION_JSON)
                .content("{\"villageId\":\"" + a.villageId() + "\"}"), a).andExpect(status().isOk()));
        assertThat(after.get("pending").size()).isZero();
        assertThat(villageRepository.findById(UUID.fromString(a.villageId())).orElseThrow().getWood()).isGreaterThan(0.0);
        perform(post(claim).contentType(MediaType.APPLICATION_JSON).content("{\"villageId\":\"" + a.villageId() + "\"}"), a)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("AWARD_ALREADY_CLAIMED"));

        // The podium shows on the profile.
        JsonNode profile = json(perform(get("/api/v1/game/players/" + a.playerId()), d));
        assertThat(profile.get("trophies").get(0).get("category").asText()).isEqualTo("ATTACK");
        assertThat(profile.get("trophies").get(0).get("place").asInt()).isEqualTo(1);
    }

    private void feat(Player p, java.time.LocalDate week, long attack, long loot) {
        featRepository.save(GamePlayerFeat.builder()
                .worldId(UUID.fromString(p.worldId()))
                .playerId(UUID.fromString(p.playerId()))
                .weekStart(week)
                .attack(attack)
                .loot(loot)
                .build());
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
