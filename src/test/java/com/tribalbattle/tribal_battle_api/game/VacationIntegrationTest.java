package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class VacationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void nobodyAttacksOrIsAttackedDuringVacation() throws Exception {
        Player resting = newPlayer("ferias");
        Player raider = newPlayer("atacante");
        arm(resting);
        arm(raider);
        String base = "/api/v1/game/worlds/" + resting.worldId() + "/vacation";

        perform(get(base), resting).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NONE"))
                .andExpect(jsonPath("$.minDays").value(2))
                .andExpect(jsonPath("$.maxDays").value(14));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"days\":1}"), resting)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VACATION_DAYS"));
        perform(delete(base), resting)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VACATION_NONE"));

        // Booked: it only starts after the delay, so attacks still go through meanwhile.
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"days\":3}"), resting)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"days\":3}"), resting)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VACATION_ALREADY"));
        perform(attack(raider, resting), raider).andExpect(status().isCreated());

        clock.advance(Duration.ofHours(12).plusMinutes(1));
        perform(get(base), resting).andExpect(jsonPath("$.status").value("ACTIVE"));
        perform(attack(raider, resting), raider)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TARGET_ON_VACATION"));
        perform(attack(resting, raider), resting)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VACATION_NO_ATTACK"));

        GameVillage target = villageRepository.findById(UUID.fromString(resting.villageId())).orElseThrow();
        JsonNode map = json(perform(get("/api/v1/game/worlds/" + raider.worldId() + "/map")
                .param("x", target.getX().toString()).param("y", target.getY().toString()).param("radius", "0"), raider));
        boolean seen = false;
        for (JsonNode v : map.get("villages")) {
            if (v.get("id").asText().equals(resting.villageId())) {
                assertThat(v.get("vacationUntil").isNull()).isFalse();
                seen = true;
            }
        }
        assertThat(seen).isTrue();

        // Coming back early: attacks work again, and a new vacation waits for the cooldown.
        JsonNode back = json(perform(delete(base), resting).andExpect(status().isOk()));
        assertThat(back.get("status").asText()).isEqualTo("NONE");
        assertThat(back.get("availableAt").isNull()).isFalse();
        perform(attack(raider, resting), raider).andExpect(status().isCreated());
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"days\":2}"), resting)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VACATION_COOLDOWN"));

        clock.advance(Duration.ofDays(7).plusMinutes(1));
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"days\":2}"), resting)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        // Cancelling before it starts costs no cooldown.
        perform(delete(base), resting).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NONE"))
                .andExpect(jsonPath("$.availableAt").isEmpty());
        perform(post(base).contentType(MediaType.APPLICATION_JSON).content("{\"days\":14}"), resting)
                .andExpect(status().isOk());
    }

    private void arm(Player player) {
        GameVillage village = villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
        village.getUnits().put(UnitType.RAIDER, 50);
        villageRepository.save(village);
    }

    private MockHttpServletRequestBuilder attack(Player from, Player to) {
        return post("/api/v1/game/villages/" + from.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + to.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":1}}");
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
