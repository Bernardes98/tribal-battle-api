package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class ReportOrganizeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameReportRepository reportRepository;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void playersFilterStarAndCleanUpReports() throws Exception {
        Player me = newPlayer("relat");
        Player other = newPlayer("alheio");
        UUID won = report(me, "ATTACK_WON", "Vitória em A");
        UUID lost = report(me, "DEFENSE_LOST", "Saqueada");
        UUID scout = report(me, "SCOUT", "Espionagem em B");
        UUID trade = report(me, "RESOURCES_RECEIVED", "Recursos");
        UUID foreign = report(other, "ATTACK_WON", "Dele");

        perform(get(list(me) + "?filter=attack"), me).andExpect(status().isOk())
                .andExpect(jsonPath("$.reports.length()").value(2))
                .andExpect(jsonPath("$.reports[0].title").value("Espionagem em B"))
                .andExpect(jsonPath("$.unread").value(4));
        perform(get(list(me) + "?filter=defense"), me).andExpect(jsonPath("$.reports[0].id").value(lost.toString()));
        perform(get(list(me) + "?filter=trade"), me).andExpect(jsonPath("$.reports[0].id").value(trade.toString()));
        perform(get(list(me) + "?filter=nada"), me).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REPORT_BAD_FILTER"));

        // Star one; reading it shows the star too.
        perform(put("/api/v1/game/reports/" + won + "/star").contentType(MediaType.APPLICATION_JSON).content("{\"starred\":true}"), me)
                .andExpect(status().isOk()).andExpect(jsonPath("$.starred").value(true));
        perform(put("/api/v1/game/reports/" + foreign + "/star").contentType(MediaType.APPLICATION_JSON).content("{\"starred\":true}"), me)
                .andExpect(status().isNotFound());
        perform(get(list(me) + "?filter=starred"), me).andExpect(jsonPath("$.reports.length()").value(1))
                .andExpect(jsonPath("$.reports[0].starred").value(true));
        perform(get("/api/v1/game/reports/" + won), me).andExpect(jsonPath("$.starred").value(true));
        perform(get(list(me) + "?filter=unread"), me).andExpect(jsonPath("$.reports.length()").value(3));

        // Mark all as read: only mine.
        perform(post(list(me) + "/read-all"), me).andExpect(status().isOk()).andExpect(jsonPath("$.changed").value(3));
        perform(get(list(me)), me).andExpect(jsonPath("$.unread").value(0));
        perform(get(list(other)), other).andExpect(jsonPath("$.unread").value(1));

        // Delete picked ones (someone else's id is ignored).
        perform(post(list(me) + "/delete").contentType(MediaType.APPLICATION_JSON)
                .content("{\"ids\":[\"" + scout + "\",\"" + foreign + "\"]}"), me)
                .andExpect(status().isOk()).andExpect(jsonPath("$.changed").value(1));
        assertThat(reportRepository.findById(foreign)).isPresent();

        // "Delete read" keeps starred and unread reports.
        UUID fresh = report(me, "SUPPORT_RECEIVED", "Apoio novo");
        perform(post(list(me) + "/delete").contentType(MediaType.APPLICATION_JSON).content("{\"ids\":null}"), me)
                .andExpect(status().isOk()).andExpect(jsonPath("$.changed").value(2));
        JsonNode left = json(perform(get(list(me)), me));
        assertThat(left.get("reports").valueStream().map(r -> r.get("id").asText()).toList())
                .containsExactlyInAnyOrder(won.toString(), fresh.toString());
    }

    private UUID report(Player p, String kind, String title) {
        clock.advance(Duration.ofSeconds(1));
        return reportRepository.save(GameReport.builder()
                .worldId(UUID.fromString(p.worldId()))
                .playerId(UUID.fromString(p.playerId()))
                .kind(kind)
                .title(title)
                .payload("{}")
                .eventAt(clock.instant())
                .build()).getId();
    }

    private String list(Player p) {
        return "/api/v1/game/worlds/" + p.worldId() + "/reports";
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
