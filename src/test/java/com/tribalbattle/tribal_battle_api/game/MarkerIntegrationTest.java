package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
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

import java.time.Instant;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class MarkerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameTribeMemberRepository memberRepository;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @Test
    void marksPlayersAndTribesWithAColour() throws Exception {
        Player me = newPlayer("marker");
        Player rival = newPlayer("rival");
        String tribeId = json(perform(post("/api/v1/game/worlds/" + rival.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Rivais " + rival.name() + "\",\"tag\":\"R" + rival.name().substring(5, 9) + "\"}"), rival)
                .andExpect(status().isCreated())).get("id").asText();

        perform(get(base(me)), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.colors.length()").value(10))
                .andExpect(jsonPath("$.marks.length()").value(0))
                .andExpect(jsonPath("$.favorites.length()").value(0));

        mark(me, "PLAYER", rival.playerId(), "#e8483b", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marks[0].targetName").value(rival.name()))
                .andExpect(jsonPath("$.marks[0].color").value("#e8483b"))
                .andExpect(jsonPath("$.marks[0].mine").value(true));
        // Marking again changes the colour instead of adding a second mark.
        mark(me, "PLAYER", rival.playerId(), "#3D8FE0", false)
                .andExpect(jsonPath("$.marks.length()").value(1))
                .andExpect(jsonPath("$.marks[0].color").value("#3d8fe0"));
        mark(me, "TRIBE", tribeId, "#7b4fd6", false)
                .andExpect(jsonPath("$.marks.length()").value(2));

        mark(me, "PLAYER", rival.playerId(), "#123456", false)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MARK_BAD_COLOR"));
        mark(me, "PLAYER", me.playerId(), "#e8483b", false)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MARK_SELF"));
        mark(me, "PLAYER", UUID.randomUUID().toString(), "#e8483b", false)
                .andExpect(status().isNotFound());
        mark(me, "VILLAGE", rival.villageId(), "#e8483b", false)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MARK_BAD_TARGET"));

        perform(delete(base(me) + "/marks/PLAYER/" + rival.playerId()), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.marks.length()").value(1))
                .andExpect(jsonPath("$.marks[0].targetType").value("TRIBE"));
    }

    @Test
    void favouriteVillagesKeepANote() throws Exception {
        Player me = newPlayer("fav");
        Player target = newPlayer("alvo");
        perform(put(base(me) + "/favorites/" + target.villageId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"  Farm rico  \"}"), me)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.favorites[0].villageId").value(target.villageId()))
                .andExpect(jsonPath("$.favorites[0].playerName").value(target.name()))
                .andExpect(jsonPath("$.favorites[0].note").value("Farm rico"));
        perform(put(base(me) + "/favorites/" + target.villageId()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"\"}"), me)
                .andExpect(jsonPath("$.favorites.length()").value(1))
                .andExpect(jsonPath("$.favorites[0].note").doesNotExist());
        perform(put(base(me) + "/favorites/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("{}"), me)
                .andExpect(status().isNotFound());
        perform(delete(base(me) + "/favorites/" + target.villageId()), me)
                .andExpect(jsonPath("$.favorites.length()").value(0));
    }

    @Test
    void sharedMarksReachTheWholeTribe() throws Exception {
        Player leader = newPlayer("lider");
        Player mate = newPlayer("colega");
        Player enemy = newPlayer("inimigo");
        Player outsider = newPlayer("fora");
        String tribeId = json(perform(post("/api/v1/game/worlds/" + leader.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Tribo " + leader.name() + "\",\"tag\":\"T" + leader.name().substring(5, 9) + "\"}"), leader)
                .andExpect(status().isCreated())).get("id").asText();
        memberRepository.save(GameTribeMember.builder().playerId(UUID.fromString(mate.playerId())).tribeId(UUID.fromString(tribeId))
                .role(GameTribeMember.Role.MEMBER).joinedAt(Instant.now()).build());

        mark(leader, "PLAYER", enemy.playerId(), "#e8483b", true).andExpect(status().isOk());
        mark(leader, "PLAYER", outsider.playerId(), "#5fbf3a", false).andExpect(status().isOk());

        // The mate sees only the shared mark, signed by the leader.
        perform(get(base(mate)), mate)
                .andExpect(jsonPath("$.marks.length()").value(1))
                .andExpect(jsonPath("$.marks[0].targetName").value(enemy.name()))
                .andExpect(jsonPath("$.marks[0].mine").value(false))
                .andExpect(jsonPath("$.marks[0].authorName").value(leader.name()));
        // Their own mark on the same player wins.
        mark(mate, "PLAYER", enemy.playerId(), "#f2d03b", false)
                .andExpect(jsonPath("$.marks.length()").value(1))
                .andExpect(jsonPath("$.marks[0].color").value("#f2d03b"))
                .andExpect(jsonPath("$.marks[0].mine").value(true));
        // Someone outside the tribe sees nothing.
        perform(get(base(outsider)), outsider).andExpect(jsonPath("$.marks.length()").value(0));
    }

    private String base(Player p) {
        return "/api/v1/game/worlds/" + p.worldId() + "/markers";
    }

    private ResultActions mark(Player p, String type, String targetId, String color, boolean shared) throws Exception {
        return perform(put(base(p) + "/marks").contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetType\":\"" + type + "\",\"targetId\":\"" + targetId + "\",\"color\":\"" + color + "\",\"shared\":" + shared + "}"), p);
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
