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

    @Test
    void listShowsResultAndLootSearchesTitlesAndStepsBetweenReports() throws Exception {
        Player me = newPlayer("cores");
        UUID clean = report(me, "ATTACK_WON", "Ataque em Vila Alta", battle(true, "{\"LANCER\":10}", "{}", 300, 400));
        UUID bloody = report(me, "ATTACK_WON", "Ataque em Vale Baixo", battle(true, "{\"LANCER\":10}", "{\"LANCER\":3}", 100, 280));
        UUID wiped = report(me, "ATTACK_LOST", "Ataque em Vila 50%_x", battle(false, "{\"LANCER\":10}", "{\"LANCER\":10}", 0, 0));
        UUID held = report(me, "DEFENSE_WON", "Defesa em Casa", "{\"attackerWon\":false,\"defenderTroops\":{\"units\":{\"LANCER\":5},\"lost\":{}}}");
        UUID trade = report(me, "RESOURCES_RECEIVED", "Recursos", "{}");

        JsonNode all = json(perform(get(list(me)), me).andExpect(status().isOk()));
        assertThat(ids(all)).containsExactly(trade.toString(), held.toString(), wiped.toString(), bloody.toString(), clean.toString());
        JsonNode rows = all.get("reports");
        assertThat(rows.get(0).get("result").isNull()).isTrue();
        assertThat(rows.get(1).get("result").asText()).isEqualTo("GREEN");
        assertThat(rows.get(2).get("result").asText()).isEqualTo("RED");
        assertThat(rows.get(2).get("loot").isNull()).isTrue();
        assertThat(rows.get(3).get("result").asText()).isEqualTo("YELLOW");
        assertThat(rows.get(3).get("loot").asLong()).isEqualTo(300);
        assertThat(rows.get(3).get("lootCapacity").asLong()).isEqualTo(280);
        assertThat(rows.get(4).get("result").asText()).isEqualTo("GREEN");
        assertThat(rows.get(4).get("loot").asLong()).isEqualTo(900);

        // Title search, case-insensitive, with the filter on top; % and _ are plain text.
        assertThat(ids(json(perform(get(list(me) + "?q=VILA"), me)))).containsExactly(wiped.toString(), clean.toString());
        assertThat(ids(json(perform(get(list(me) + "?q=vila&filter=defense"), me)))).isEmpty();
        assertThat(ids(json(perform(get(list(me)).param("q", "50%_"), me)))).containsExactly(wiped.toString());
        assertThat(ids(json(perform(get(list(me)).param("q", "%"), me)))).containsExactly(wiped.toString());
        perform(get(list(me) + "?q=" + "a".repeat(61)), me).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_SEARCH_TOO_LONG"));

        // Older and newer neighbours, in the list's order.
        perform(get("/api/v1/game/reports/" + wiped), me).andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("RED"))
                .andExpect(jsonPath("$.previousId").value(bloody.toString()))
                .andExpect(jsonPath("$.nextId").value(held.toString()));
        perform(get("/api/v1/game/reports/" + clean), me).andExpect(jsonPath("$.previousId").doesNotExist());
        perform(get("/api/v1/game/reports/" + trade), me).andExpect(jsonPath("$.nextId").doesNotExist());
    }

    private static String battle(boolean won, String units, String lost, long each, long capacity) {
        return "{\"attackerWon\":" + won + ",\"attackerTroops\":{\"units\":" + units + ",\"lost\":" + lost + "},"
                + "\"loot\":{\"wood\":" + each + ",\"stone\":" + each + ",\"iron\":" + each + ",\"capacity\":" + capacity + "}}";
    }

    private static java.util.List<String> ids(JsonNode list) {
        return list.get("reports").valueStream().map(r -> r.get("id").asText()).toList();
    }

    private UUID report(Player p, String kind, String title) {
        return report(p, kind, title, "{}");
    }

    private UUID report(Player p, String kind, String title, String payload) {
        clock.advance(Duration.ofSeconds(1));
        return reportRepository.save(GameReport.builder()
                .worldId(UUID.fromString(p.worldId()))
                .playerId(UUID.fromString(p.playerId()))
                .kind(kind)
                .title(title)
                .payload(payload)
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
