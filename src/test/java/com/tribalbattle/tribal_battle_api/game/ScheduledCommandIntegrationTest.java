package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.ScheduledCommandRunner;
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
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class ScheduledCommandIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private ScheduledCommandRunner runner;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void scheduledSendsLeaveOnTimeOrFailWithAReason() throws Exception {
        Player sender = newPlayer("agenda");
        Player other = newPlayer("alvo");
        setRaiders(sender, 50);
        String list = "/api/v1/game/worlds/" + sender.worldId() + "/scheduled-commands";
        String create = "/api/v1/game/villages/" + sender.villageId() + "/scheduled-commands";
        Instant now = clock.instant();

        perform(schedule(create, other, "ATTACK", 10, now.plusSeconds(5), null), sender)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SCHEDULE_TOO_SOON"));
        perform(schedule(create, other, "ATTACK", 10, now.plusSeconds(60), now.plusSeconds(600)), sender)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SCHEDULE_TIME"));
        perform(schedule(create, other, "ATTACK", 10, null, null), sender)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SCHEDULE_TIME"));
        perform(schedule(create, other, "ATTACK", 10, now.plus(Duration.ofDays(8)), null), sender)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SCHEDULE_TOO_FAR"));
        perform(schedule(create, sender, "ATTACK", 10, now.plusSeconds(60), null), sender)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("COMMAND_SAME_VILLAGE"));

        // An attack planned to land in a day, and a support leaving in 1 min
        Instant landing = now.plus(Duration.ofDays(1));
        JsonNode state = json(perform(schedule(create, other, "ATTACK", 20, null, landing), sender).andExpect(status().isOk()));
        JsonNode attack = state.get("pending").get(0);
        assertThat(Instant.parse(attack.get("arriveAt").asText())).isEqualTo(landing);
        Instant attackLeaves = Instant.parse(attack.get("sendAt").asText());
        assertThat(attackLeaves).isBefore(landing).isAfter(now);
        state = json(perform(schedule(create, other, "SUPPORT", 5, now.plusSeconds(60), null), sender).andExpect(status().isOk()));
        assertThat(state.get("pending")).hasSize(2);
        JsonNode support = state.get("pending").get(0);
        assertThat(support.get("type").asText()).isEqualTo("SUPPORT");
        assertThat(support.get("arriveAt").isNull()).isFalse();

        // Not due yet
        runner.run(clock.instant());
        assertThat(json(perform(get(list), sender)).get("pending")).hasSize(2);

        clock.advance(Duration.ofSeconds(61));
        assertThat(runner.run(clock.instant())).isEqualTo(1);
        state = json(perform(get(list), sender));
        assertThat(state.get("pending")).hasSize(1);
        assertThat(state.get("recent").get(0).get("status").asText()).isEqualTo("SENT");
        assertThat(villageRepository.findById(UUID.fromString(sender.villageId())).orElseThrow().unitCount(UnitType.RAIDER)).isEqualTo(45);
        JsonNode movements = json(perform(get("/api/v1/game/villages/" + sender.villageId() + "/movements"), sender));
        assertThat(movements.get("commands").toString()).contains("SUPPORT");

        // The troops are gone by the time the attack should leave: it fails with the reason.
        setRaiders(sender, 3);
        clock.advance(Duration.between(clock.instant(), attackLeaves.plusSeconds(1)));
        runner.run(clock.instant());
        state = json(perform(get(list), sender));
        assertThat(state.get("pending")).isEmpty();
        JsonNode failed = state.get("recent").get(0);
        assertThat(failed.get("status").asText()).isEqualTo("FAILED");
        assertThat(failed.get("error").asText()).contains("Tropas insuficientes");

        // Cancelling: only pending ones, only your own
        state = json(perform(schedule(create, other, "ATTACK", 1, clock.instant().plusSeconds(120), null), sender));
        String id = state.get("pending").get(0).get("id").asText();
        perform(delete(list + "/" + failed.get("id").asText()), sender)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SCHEDULE_NOT_PENDING"));
        perform(delete("/api/v1/game/worlds/" + other.worldId() + "/scheduled-commands/" + id), other).andExpect(status().isNotFound());
        perform(delete(list + "/" + id), sender).andExpect(status().isOk()).andExpect(jsonPath("$.pending").isEmpty());
    }

    private void setRaiders(Player player, int amount) {
        GameVillage village = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        village.getUnits().put(UnitType.RAIDER, amount);
        villageRepository.save(village);
    }

    private MockHttpServletRequestBuilder schedule(String url, Player target, String type, int raiders, Instant sendAt, Instant arriveAt) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content("{\"targetVillageId\":\"" + target.villageId()
                + "\",\"type\":\"" + type + "\",\"units\":{\"RAIDER\":" + raiders + "}"
                + (sendAt == null ? "" : ",\"sendAt\":\"" + sendAt + "\"")
                + (arriveAt == null ? "" : ",\"arriveAt\":\"" + arriveAt + "\"") + "}");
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
