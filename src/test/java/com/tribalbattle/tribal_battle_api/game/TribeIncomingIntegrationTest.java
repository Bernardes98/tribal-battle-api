package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import com.tribalbattle.tribal_battle_api.game.repository.GameCommandRepository;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class TribeIncomingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameCommandRepository commandRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void membersSeeEveryAttackComingAtTheTribe() throws Exception {
        Player leader = newPlayer("vigia");
        Player mate = newPlayer("alvo");
        Player enemy = newPlayer("inimigo");
        String tribeId = json(perform(post("/api/v1/game/worlds/" + leader.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Vigias " + leader.name() + "\",\"tag\":\"V" + leader.name().substring(5, 9) + "\"}"), leader)
                .andExpect(status().isCreated())).get("id").asText();
        String inviteId = json(perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + mate.name() + "\"}"), leader)).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), mate).andExpect(status().isOk());

        String url = "/api/v1/game/worlds/" + leader.worldId() + "/tribe-incoming";
        perform(get(url), leader).andExpect(status().isOk())
                .andExpect(jsonPath("$.inTribe").value(true))
                .andExpect(jsonPath("$.attacks").isEmpty());

        attack(enemy, mate, Duration.ofMinutes(40), CommandType.ATTACK);
        attack(enemy, leader, Duration.ofMinutes(10), CommandType.ATTACK);
        attack(enemy, mate, Duration.ofMinutes(5), CommandType.SUPPORT);

        JsonNode list = json(perform(get(url), leader).andExpect(status().isOk()));
        assertThat(list.get("attacks")).hasSize(2);
        // Soonest first; troops stay hidden as in the Rally point.
        assertThat(list.get("attacks").get(0).get("target").get("id").asText()).isEqualTo(leader.villageId());
        assertThat(list.get("attacks").get(1).get("target").get("playerName").asText()).isEqualTo(mate.name());
        assertThat(list.get("attacks").get(1).get("source").get("playerName").asText()).isEqualTo(enemy.name());
        assertThat(list.get("attacks").get(1).get("direction").asText()).isEqualTo("INCOMING");
        assertThat(list.get("attacks").get(1).get("units").isNull()).isTrue();
        // The mate sees the same list.
        perform(get(url), mate).andExpect(jsonPath("$.attacks.length()").value(2));
        // Someone without a tribe gets nothing.
        perform(get(url), enemy).andExpect(jsonPath("$.inTribe").value(false)).andExpect(jsonPath("$.attacks").isEmpty());
    }

    private void attack(Player from, Player to, Duration in, CommandType type) {
        java.util.Map<UnitType, Integer> units = new java.util.EnumMap<>(UnitType.class);
        units.put(UnitType.RAM, 5);
        commandRepository.save(GameCommand.builder()
                .worldId(UUID.fromString(from.worldId()))
                .type(type)
                .originVillageId(UUID.fromString(from.villageId()))
                .sourceVillageId(UUID.fromString(from.villageId()))
                .targetVillageId(UUID.fromString(to.villageId()))
                .sentAt(clock.instant())
                .arrivesAt(clock.instant().plus(in))
                .lootWood(0L).lootStone(0L).lootIron(0L)
                .units(units)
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
