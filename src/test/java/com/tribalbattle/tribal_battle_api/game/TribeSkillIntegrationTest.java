package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class TribeSkillIntegrationTest {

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
    void membersDonateAndLeadersBuySkillsForEveryone() throws Exception {
        Player founder = newPlayer("tesoureiro");
        Player recruit = newPlayer("doador");
        Player outsider = newPlayer("estranho");
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String tribeId = json(perform(post("/api/v1/game/worlds/" + founder.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Cofre " + suffix + "\",\"tag\":\"C" + suffix + "\"}"), founder)
                .andExpect(status().isCreated())).get("id").asText();
        perform(post("/api/v1/game/tribes/" + tribeId + "/invites")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + recruit.name() + "\"}"), founder)
                .andExpect(status().isCreated());
        String inviteId = json(perform(get("/api/v1/game/worlds/" + recruit.worldId() + "/tribe"), recruit))
                .get("invites").get(0).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), recruit).andExpect(status().isOk());

        fill(founder, 20_000);
        fill(recruit, 20_000);

        JsonNode skills = json(perform(get("/api/v1/game/tribes/" + tribeId + "/skills"), recruit).andExpect(status().isOk()));
        assertThat(skills.get("treasury").asLong()).isZero();
        assertThat(skills.get("canManage").asBoolean()).isFalse();
        assertThat(skills.get("skills").size()).isEqualTo(3);
        assertThat(skills.get("skills").get(0).get("nextCost").asLong()).isEqualTo(20_000);

        perform(get("/api/v1/game/tribes/" + tribeId + "/skills"), outsider)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRIBE_NOT_MEMBER"));
        perform(donation(tribeId, outsider, 500, 0, 0), outsider)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRIBE_NOT_MEMBER"));
        perform(donation(tribeId, founder, 50, 0, 0), founder)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TRIBE_DONATION_TOO_SMALL"));
        perform(donation(tribeId, founder, 25_000, 0, 0), founder)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_RESOURCES"));

        skills = json(perform(donation(tribeId, founder, 10_000, 5_000, 5_000), founder).andExpect(status().isOk()));
        assertThat(skills.get("treasury").asLong()).isEqualTo(20_000);
        assertThat(skills.get("donors").get(0).get("name").asText()).isEqualTo(founder.name());
        assertThat(skills.get("donors").get(0).get("donated").asLong()).isEqualTo(20_000);
        GameVillage paid = villageRepository.findById(UUID.fromString(founder.villageId())).orElseThrow();
        assertThat(paid.getWood()).isLessThan(10_100.0);

        perform(post("/api/v1/game/tribes/" + tribeId + "/skills/DEFENSE/upgrade"), recruit)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));
        perform(post("/api/v1/game/tribes/" + tribeId + "/skills/MAGIC/upgrade"), founder)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TRIBE_SKILL_UNKNOWN"));

        skills = json(perform(post("/api/v1/game/tribes/" + tribeId + "/skills/DEFENSE/upgrade"), founder).andExpect(status().isOk()));
        assertThat(skills.get("treasury").asLong()).isEqualTo(5_000);
        assertThat(skills.get("skills").get(1).get("level").asInt()).isEqualTo(1);
        assertThat(skills.get("skills").get(1).get("nextCost").asLong()).isEqualTo(30_000);
        assertThat(village(recruit).getTribeDefense()).isEqualTo(1);
        assertThat(village(founder).getTribeDefense()).isEqualTo(1);

        perform(post("/api/v1/game/tribes/" + tribeId + "/skills/HARVEST/upgrade"), founder)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRIBE_TREASURY_LOW"));

        double before = json(perform(get("/api/v1/game/villages/" + recruit.villageId()), recruit)).get("production").get("wood").asDouble();
        perform(donation(tribeId, recruit, 15_000, 0, 0), recruit).andExpect(status().isOk());
        perform(post("/api/v1/game/tribes/" + tribeId + "/skills/HARVEST/upgrade"), founder).andExpect(status().isOk());
        assertThat(village(recruit).getTribeHarvest()).isEqualTo(1);
        double after = json(perform(get("/api/v1/game/villages/" + recruit.villageId()), recruit)).get("production").get("wood").asDouble();
        assertThat(after).isGreaterThan(before);
        JsonNode bonus = json(perform(get("/api/v1/game/villages/" + recruit.villageId()), recruit)).get("tribeBonus");
        assertThat(bonus.get("harvestLevel").asInt()).isEqualTo(1);
        assertThat(bonus.get("defenseLevel").asInt()).isEqualTo(1);
        assertThat(bonus.get("attackLevel").asInt()).isZero();
        assertThat(bonus.get("harvest").asDouble()).isEqualTo(0.03);
        assertThat(bonus.get("defense").asDouble()).isEqualTo(0.02);
        JsonNode prefill = json(perform(get("/api/v1/game/villages/" + founder.villageId() + "/simulate/prefill")
                .param("target", recruit.villageId()), founder).andExpect(status().isOk()));
        assertThat(prefill.get("attackTribe").asInt()).isZero();
        assertThat(prefill.get("defenseTribe").asInt()).isEqualTo(1);

        perform(post("/api/v1/game/tribes/" + tribeId + "/leave"), recruit).andExpect(status().is2xxSuccessful());
        GameVillage left = village(recruit);
        assertThat(left.getTribeHarvest()).isZero();
        assertThat(left.getTribeDefense()).isZero();
        assertThat(village(founder).getTribeHarvest()).isEqualTo(1);
    }

    private void fill(Player player, double amount) {
        GameVillage village = village(player);
        village.getBuildings().put(BuildingType.WAREHOUSE, 25);
        village.setWood(amount);
        village.setStone(amount);
        village.setIron(amount);
        village.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(village);
    }

    private GameVillage village(Player player) {
        return villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
    }

    private MockHttpServletRequestBuilder donation(String tribeId, Player player, long wood, long stone, long iron) {
        return post("/api/v1/game/tribes/" + tribeId + "/donations")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"villageId\":\"" + player.villageId() + "\",\"wood\":" + wood + ",\"stone\":" + stone + ",\"iron\":" + iron + "}");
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
