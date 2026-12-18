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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class SharedReportIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameReportRepository reportRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void membersShareReportsThroughTheChat() throws Exception {
        Player leader = newPlayer("relator");
        Player mate = newPlayer("leitor");
        Player outsider = newPlayer("curioso");
        String tribeId = json(perform(post("/api/v1/game/worlds/" + leader.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Relatores " + leader.name().substring(7) + "\",\"tag\":\"R" + leader.name().substring(7, 11) + "\",\"description\":\"\"}"), leader)
                .andExpect(status().isCreated())).get("id").asText();
        String inviteId = json(perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + mate.name() + "\"}"), leader)).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), mate).andExpect(status().isOk());

        String reportId = report(leader, "Espionagem em Aldeia X").toString();
        String outsiderReport = report(outsider, "Relatório de fora").toString();
        clock.advance(Duration.ofSeconds(2));

        // Share with a comment.
        JsonNode line = json(perform(post("/api/v1/game/reports/" + reportId + "/share").contentType(MediaType.APPLICATION_JSON)
                .content("{\"comment\":\"Olhem as defesas dele\"}"), leader).andExpect(status().isCreated()));
        assertThat(line.get("body").asText()).isEqualTo("Olhem as defesas dele");
        assertThat(line.get("mine").asBoolean()).isTrue();
        assertThat(line.get("report").get("kind").asText()).isEqualTo("SCOUT");
        assertThat(line.get("report").get("title").asText()).isEqualTo("Espionagem em Aldeia X");
        String sharedId = line.get("report").get("id").asText();

        // Only once per tribe, only your own reports, only with a tribe.
        perform(post("/api/v1/game/reports/" + reportId + "/share"), leader)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT_ALREADY_SHARED"));
        perform(post("/api/v1/game/reports/" + reportId + "/share"), mate)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("REPORT_NOT_FOUND"));
        perform(post("/api/v1/game/reports/" + outsiderReport + "/share"), outsider)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHAT_NO_TRIBE"));

        // The mate sees the line with the report and opens it.
        JsonNode chat = json(perform(get(chat(mate)), mate));
        JsonNode last = chat.get("messages").get(chat.get("messages").size() - 1);
        assertThat(last.get("report").get("id").asText()).isEqualTo(sharedId);
        assertThat(last.get("mine").asBoolean()).isFalse();
        perform(get("/api/v1/game/worlds/" + mate.worldId() + "/shared-reports/" + sharedId), mate)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Espionagem em Aldeia X"))
                .andExpect(jsonPath("$.payload.wallAfter").value(3))
                .andExpect(jsonPath("$.sharedBy").value(leader.name()));
        perform(get("/api/v1/game/worlds/" + outsider.worldId() + "/shared-reports/" + sharedId), outsider)
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("SHARED_REPORT_NOT_FOUND"));

        // The copy outlives the original.
        perform(delete("/api/v1/game/reports/" + reportId), leader).andExpect(status().is2xxSuccessful());
        perform(get("/api/v1/game/worlds/" + mate.worldId() + "/shared-reports/" + sharedId), mate)
                .andExpect(status().isOk());

        // Without a comment the line says what happened; plain lines carry no report.
        String second = report(leader, "Ataque em Aldeia Y").toString();
        clock.advance(Duration.ofSeconds(2));
        perform(post("/api/v1/game/reports/" + second + "/share"), leader).andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Compartilhou um relatório."));
        clock.advance(Duration.ofSeconds(2));
        perform(post(chat(leader)).contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"oi\"}"), leader)
                .andExpect(status().isCreated()).andExpect(jsonPath("$.report").doesNotExist());

        // A member who leaves can no longer open the tribe's reports.
        perform(delete("/api/v1/game/tribes/" + tribeId + "/members/" + mate.playerId()), leader).andExpect(status().isOk());
        perform(get("/api/v1/game/worlds/" + mate.worldId() + "/shared-reports/" + sharedId), mate)
                .andExpect(status().isNotFound());
    }

    private UUID report(Player p, String title) {
        return reportRepository.save(GameReport.builder()
                .worldId(UUID.fromString(p.worldId()))
                .playerId(UUID.fromString(p.playerId()))
                .kind("SCOUT")
                .title(title)
                .eventAt(clock.instant())
                .payload("{\"wallAfter\":3,\"defenderTroops\":{\"units\":{\"LANCER\":30}}}")
                .build()).getId();
    }

    private String chat(Player p) {
        return "/api/v1/game/worlds/" + p.worldId() + "/tribe-chat";
    }

    private ResultActions say(Player p, String body) throws Exception {
        return perform(post(chat(p)).contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"" + body + "\"}"), p);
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
