package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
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

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class SimulatorIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private GameReportRepository reportRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void simulatesWithThreeLuckLevels() throws Exception {
        Player p = newPlayer("sim");
        simulate(p, "{\"attackers\":{\"RAIDER\":300,\"RAM\":20},\"defenders\":{\"LANCER\":100},"
                + "\"wall\":5,\"attackResearch\":0,\"defenseResearch\":0,\"morale\":100,\"night\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results.length()").value(3))
                .andExpect(jsonPath("$.results[0].label").value("Com azar"))
                .andExpect(jsonPath("$.results[1].attackerWon").value(true))
                .andExpect(jsonPath("$.results[1].defenderSurvivors.LANCER").doesNotExist())
                .andExpect(jsonPath("$.results[1].defenderLost.LANCER").value(100))
                .andExpect(jsonPath("$.results[1].defenderLostPopulation").value(100));

        simulate(p, "{\"attackers\":{},\"defenders\":{},\"wall\":0,\"attackResearch\":0,\"defenseResearch\":0,\"morale\":100,\"night\":false}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SIM_NO_ATTACKERS"));
        simulate(p, "{\"attackers\":{\"DRAGON\":1},\"defenders\":{},\"wall\":0,\"attackResearch\":0,\"defenseResearch\":0,\"morale\":100,\"night\":false}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SIM_BAD_UNIT"));
        simulate(p, "{\"attackers\":{\"RAIDER\":1},\"defenders\":{},\"wall\":30,\"attackResearch\":0,\"defenseResearch\":0,\"morale\":100,\"night\":false}")
                .andExpect(status().isBadRequest());
        simulate(p, "{\"attackers\":{\"RAIDER\":1,\"HERO\":1},\"defenders\":{},\"wall\":0,\"attackResearch\":0,\"defenseResearch\":0,\"morale\":100,\"night\":false,\"attackerItem\":\"NOPE\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SIM_BAD_ITEM"));
    }

    @Test
    void prefillsYourTroopsAndYourLatestReport() throws Exception {
        Player me = newPlayer("pre");
        Player target = newPlayer("alvo");
        GameVillage village = villageRepository.findById(UUID.fromString(me.villageId())).orElseThrow();
        village.getUnits().put(UnitType.RAIDER, 40);
        villageRepository.save(village);

        String url = "/api/v1/game/villages/" + me.villageId() + "/simulate/prefill?target=" + target.villageId();
        perform(get(url), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attackers.RAIDER").value(40))
                .andExpect(jsonPath("$.barbarian").value(false))
                .andExpect(jsonPath("$.defenders").isEmpty())
                .andExpect(jsonPath("$.intelAt").doesNotExist());

        // A scouting report on the target: the simulator starts from what the scouts saw.
        reportRepository.save(GameReport.builder()
                .worldId(UUID.fromString(me.worldId()))
                .playerId(UUID.fromString(me.playerId()))
                .kind("SCOUT")
                .title("Espionagem")
                .eventAt(clock.instant())
                .payload("{\"defender\":{\"id\":\"" + target.villageId() + "\"},\"wallAfter\":3,"
                        + "\"defenderTroops\":{\"units\":{\"LANCER\":30,\"ARCHER\":10},\"lost\":{\"LANCER\":5}}}")
                .build());
        perform(get(url), me)
                .andExpect(jsonPath("$.defenders.LANCER").value(25))
                .andExpect(jsonPath("$.defenders.ARCHER").value(10))
                .andExpect(jsonPath("$.wall").value(3))
                .andExpect(jsonPath("$.intelAt").exists());

        // Only from a village of yours.
        perform(get(url), target).andExpect(status().isNotFound());
    }

    private ResultActions simulate(Player p, String body) throws Exception {
        return perform(post("/api/v1/game/simulate").contentType(MediaType.APPLICATION_JSON).content(body), p);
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
