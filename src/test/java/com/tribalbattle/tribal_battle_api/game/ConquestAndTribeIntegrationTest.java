package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.CommandProcessor;
import org.junit.jupiter.api.BeforeEach;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class ConquestAndTribeIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private CommandProcessor processor;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    @BeforeEach
    void deterministic() {
        processor.setLuck(() -> 0);
        processor.setEmissaryDrop(() -> 30);
    }

    @Test
    void emissariesConquerAVillageAndTheLoserCanStartOver() throws Exception {
        Player conqueror = newPlayer("conq");
        Player victim = newPlayer("victim");
        give(conqueror.villageId(), UnitType.RAIDER, 500);
        give(conqueror.villageId(), UnitType.EMISSARY, 5);

        // One emissary: loyalty drops but the village holds.
        send(conqueror, victim.villageId(), "{\"RAIDER\":100,\"EMISSARY\":1}");
        clock.advance(Duration.ofDays(2));
        perform(get("/api/v1/game/villages/" + conqueror.villageId()), conqueror).andExpect(status().isOk());
        GameVillage target = villageRepository.findById(UUID.fromString(victim.villageId())).orElseThrow();
        assertThat(target.getPlayerId().toString()).isEqualTo(victim.playerId());
        assertThat(target.getLoyalty()).isLessThan(100);

        // Loyalty regenerates one point per hour since the battle.
        assertThat(target.getLoyalty()).isEqualTo(70.0);
        double hours = Duration.between(target.getResourcesUpdatedAt(), clock.instant()).toMillis() / 3_600_000.0;
        perform(get("/api/v1/game/villages/" + victim.villageId()), victim)
                .andExpect(jsonPath("$.loyalty").value((int) Math.floor(Math.min(100, 70 + hours))));

        // Loyalty is back to 100 by now; four emissaries (4 x 30) finish the job.
        send(conqueror, victim.villageId(), "{\"RAIDER\":300,\"EMISSARY\":4}");
        clock.advance(Duration.ofDays(2));
        perform(get("/api/v1/game/villages/" + conqueror.villageId()), conqueror).andExpect(status().isOk());

        target = villageRepository.findById(UUID.fromString(victim.villageId())).orElseThrow();
        assertThat(target.getPlayerId().toString()).isEqualTo(conqueror.playerId());
        assertThat(target.getLoyalty()).isEqualTo(25.0);

        perform(get("/api/v1/game/worlds/" + conqueror.worldId() + "/me"), conqueror)
                .andExpect(jsonPath("$.villages.length()").value(2));
        perform(get("/api/v1/game/villages/" + victim.villageId()), conqueror).andExpect(status().isOk());
        perform(get("/api/v1/game/villages/" + victim.villageId()), victim).andExpect(status().isNotFound());

        JsonNode conquerorReports = json(perform(get("/api/v1/game/worlds/" + conqueror.worldId() + "/reports"), conqueror));
        assertThat(conquerorReports.get("reports").get(0).get("kind").asText()).isEqualTo("CONQUEST");
        JsonNode victimReports = json(perform(get("/api/v1/game/worlds/" + victim.worldId() + "/reports"), victim));
        assertThat(victimReports.get("reports").get(0).get("kind").asText()).isEqualTo("VILLAGE_LOST");

        // One emissary stayed in the conquered village; the rest came back.
        GameVillage home = villageRepository.findById(UUID.fromString(conqueror.villageId())).orElseThrow();
        assertThat(home.unitCount(UnitType.EMISSARY)).isEqualTo(4);
        assertThat(home.getAwayPopulation()).isZero();

        // The victim lost every village and may start over.
        perform(post("/api/v1/game/worlds/" + victim.worldId() + "/join"), victim)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.villages.length()").value(1));
    }

    @Test
    void conquestsShowInTheWorldFeedAndInBothProfiles() throws Exception {
        Player conqueror = newPlayer("feed");
        Player victim = newPlayer("feedv");
        Player bystander = newPlayer("feedb");
        String tag = "F" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        perform(post("/api/v1/game/worlds/" + conqueror.worldId() + "/tribes").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Feed " + tag + "\",\"tag\":\"" + tag + "\"}"), conqueror)
                .andExpect(status().isCreated());
        String feed = "/api/v1/game/worlds/" + conqueror.worldId() + "/conquests";
        long todayBefore = json(perform(get(feed), bystander)).get("summary").get("conquestsToday").asLong();
        int points = villageRepository.findById(UUID.fromString(victim.villageId())).orElseThrow().getPoints();

        give(conqueror.villageId(), UnitType.RAIDER, 500);
        give(conqueror.villageId(), UnitType.EMISSARY, 4);
        send(conqueror, victim.villageId(), "{\"RAIDER\":300,\"EMISSARY\":4}");
        clock.advance(Duration.ofHours(30));

        // Anyone in the world sees it, newest first, with the world summary.
        JsonNode all = json(perform(get(feed), bystander).andExpect(status().isOk()));
        JsonNode first = all.get("conquests").get(0);
        assertThat(all.get("filter").asText()).isEqualTo("ALL");
        assertThat(all.get("hasTribe").asBoolean()).isFalse();
        assertThat(first.get("villageId").asText()).isEqualTo(victim.villageId());
        assertThat(first.get("points").asInt()).isEqualTo(points);
        assertThat(first.get("winner").get("playerName").asText()).isEqualTo(conqueror.name());
        assertThat(first.get("winner").get("tribeTag").asText()).isEqualTo(tag);
        assertThat(first.get("loser").get("playerName").asText()).isEqualTo(victim.name());
        assertThat(first.get("loser").get("tribeTag").isNull()).isTrue();
        JsonNode summary = all.get("summary");
        assertThat(summary.get("players").asLong()).isGreaterThanOrEqualTo(3);
        assertThat(summary.get("villages").asLong()).isGreaterThanOrEqualTo(summary.get("barbarianVillages").asLong());
        assertThat(summary.get("conquestsToday").asLong()).isBetween(0L, todayBefore + 1);

        // The tribe filters: won by my tribe, lost by my tribe; without a tribe both are empty.
        assertThat(json(perform(get(feed).param("filter", "tribe"), conqueror)).get("conquests").get(0)
                .get("villageId").asText()).isEqualTo(victim.villageId());
        assertThat(json(perform(get(feed).param("filter", "against"), conqueror)).get("conquests").toString())
                .doesNotContain(victim.villageId());
        perform(get(feed).param("filter", "tribe"), bystander)
                .andExpect(jsonPath("$.hasTribe").value(false))
                .andExpect(jsonPath("$.conquests.length()").value(0));
        perform(get(feed).param("filter", "nope"), bystander)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CONQUEST_FILTER"));

        // Both profiles list it.
        perform(get("/api/v1/game/players/" + conqueror.playerId()), bystander)
                .andExpect(jsonPath("$.conquests[0].villageId").value(victim.villageId()));
        perform(get("/api/v1/game/players/" + victim.playerId()), bystander)
                .andExpect(jsonPath("$.conquests[0].winner.playerId").value(conqueror.playerId()));
    }

    @Test
    void defendersLabelIncomingAttacksAndTheirTribeSeesIt() throws Exception {
        Player attacker = newPlayer("lab");
        Player victim = newPlayer("labv");
        Player mate = newPlayer("labm");
        Player stranger = newPlayer("labs");
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String tribeId = json(perform(post("/api/v1/game/worlds/" + victim.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Muralha " + suffix + "\",\"tag\":\"M" + suffix + "\"}"), victim)
                .andExpect(status().isCreated())).get("id").asText();
        perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + mate.name() + "\"}"), victim).andExpect(status().isCreated());
        String inviteId = json(perform(get("/api/v1/game/worlds/" + mate.worldId() + "/tribe"), mate))
                .get("invites").get(0).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), mate).andExpect(status().isOk());

        give(attacker.villageId(), UnitType.RAIDER, 50);
        send(attacker, victim.villageId(), "{\"RAIDER\":10}");
        String commandId = json(perform(get("/api/v1/game/villages/" + attacker.villageId() + "/movements"), attacker))
                .get("commands").get(0).get("id").asText();
        String label = "/api/v1/game/commands/" + commandId + "/label";

        perform(put(label).contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"  Nobre   provável \"}"), victim)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").value("Nobre provável"))
                .andExpect(jsonPath("$.labelBy").value(victim.name()));
        perform(get("/api/v1/game/villages/" + victim.villageId() + "/movements"), victim)
                .andExpect(jsonPath("$.commands[0].label").value("Nobre provável"));

        // The tribe sees it and may change it.
        perform(get("/api/v1/game/worlds/" + mate.worldId() + "/tribe-incoming"), mate)
                .andExpect(jsonPath("$.attacks[0].label").value("Nobre provável"));
        perform(put(label).contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"Fake\"}"), mate)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.labelBy").value(mate.name()));

        // The attacker never sees it, and neither attacker nor outsiders can set it.
        perform(get("/api/v1/game/villages/" + attacker.villageId() + "/movements"), attacker)
                .andExpect(jsonPath("$.commands[0].label").doesNotExist());
        perform(put(label).contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"x\"}"), attacker)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("INCOMING_NOT_FOUND"));
        perform(put(label).contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"x\"}"), stranger)
                .andExpect(status().isNotFound());

        perform(put(label).contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"" + "a".repeat(31) + "\"}"), victim)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LABEL_TOO_LONG"));
        perform(put(label).contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"  \"}"), victim)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.label").doesNotExist());
    }

    @Test
    void cannotAttackOwnVillageNorSendEmissariesTooFar() throws Exception {
        Player player = newPlayer("self");
        give(player.villageId(), UnitType.EMISSARY, 1);
        GameVillage far = villageRepository.findById(UUID.fromString(newPlayer("far").villageId())).orElseThrow();
        far.setX(5);
        far.setY(5);
        villageRepository.save(far);

        perform(post("/api/v1/game/villages/" + player.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + far.getId() + "\",\"type\":\"ATTACK\",\"units\":{\"EMISSARY\":1}}"), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMMAND_EMISSARY_TOO_FAR"));
    }

    @Test
    void tribeLifecycleWithInvitesRolesDiplomacyAndRanking() throws Exception {
        Player founder = newPlayer("founder");
        Player recruit = newPlayer("recruit");
        Player rival = newPlayer("rival");
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();

        JsonNode tribe = json(perform(post("/api/v1/game/worlds/" + founder.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Lobos " + suffix + "\",\"tag\":\"L" + suffix + "\",\"description\":\"Uivamos\"}"), founder)
                .andExpect(status().isCreated()));
        String tribeId = tribe.get("id").asText();
        assertThat(tribe.get("members").get(0).get("role").asText()).isEqualTo("FOUNDER");

        perform(post("/api/v1/game/worlds/" + founder.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Outra " + suffix + "\",\"tag\":\"O" + suffix + "\"}"), founder)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRIBE_ALREADY_MEMBER"));

        perform(post("/api/v1/game/tribes/" + tribeId + "/invites")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + recruit.name() + "\"}"), founder)
                .andExpect(status().isCreated());

        // Only leaders invite
        perform(post("/api/v1/game/tribes/" + tribeId + "/invites")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + rival.name() + "\"}"), rival)
                .andExpect(status().isNotFound());

        JsonNode mine = json(perform(get("/api/v1/game/worlds/" + recruit.worldId() + "/tribe"), recruit));
        assertThat(mine.get("tribe").isNull()).isTrue();
        String inviteId = mine.get("invites").get(0).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), recruit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members.length()").value(2));

        // Map shows the tribe relation
        GameVillage founderVillage = villageRepository.findById(UUID.fromString(founder.villageId())).orElseThrow();
        JsonNode map = json(perform(get("/api/v1/game/worlds/" + recruit.worldId() + "/map")
                .param("x", founderVillage.getX().toString()).param("y", founderVillage.getY().toString()).param("radius", "1"), recruit));
        JsonNode seen = null;
        for (JsonNode v : map.get("villages")) {
            if (v.get("id").asText().equals(founder.villageId())) {
                seen = v;
            }
        }
        assertThat(seen).isNotNull();
        assertThat(seen.get("relation").asText()).isEqualTo("TRIBE");
        assertThat(seen.get("tribeTag").asText()).isEqualTo("L" + suffix);

        // Roles: members cannot kick, founder promotes
        perform(delete("/api/v1/game/tribes/" + tribeId + "/members/" + founder.playerId()), recruit)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRIBE_NOT_LEADER"));
        perform(put("/api/v1/game/tribes/" + tribeId + "/members/" + recruit.playerId() + "/role")
                .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"LEADER\"}"), founder)
                .andExpect(status().isOk());

        // Diplomacy
        String rivalTribe = json(perform(post("/api/v1/game/worlds/" + rival.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ursos " + suffix + "\",\"tag\":\"U" + suffix + "\"}"), rival)).get("id").asText();
        perform(put("/api/v1/game/tribes/" + tribeId + "/relations/" + rivalTribe)
                .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"ENEMY\"}"), recruit)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relations[0].type").value("ENEMY"));

        JsonNode ranking = json(perform(get("/api/v1/game/worlds/" + founder.worldId() + "/ranking"), founder));
        boolean listed = false;
        for (JsonNode t : ranking.get("tribes")) {
            if (t.get("tribeId").asText().equals(tribeId)) {
                listed = true;
                assertThat(t.get("members").asLong()).isEqualTo(2);
                assertThat(t.get("mine").asBoolean()).isTrue();
            }
        }
        assertThat(listed).isTrue();

        perform(get("/api/v1/game/players/" + recruit.playerId()), rival)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tribe.tag").value("L" + suffix));

        // Founder leaves: the leader inherits the tribe; last one out dissolves it.
        perform(post("/api/v1/game/tribes/" + tribeId + "/leave"), founder).andExpect(status().isNoContent());
        perform(get("/api/v1/game/tribes/" + tribeId), recruit)
                .andExpect(jsonPath("$.members[0].role").value("FOUNDER"));
        perform(post("/api/v1/game/tribes/" + tribeId + "/leave"), recruit).andExpect(status().isNoContent());
        perform(get("/api/v1/game/tribes/" + tribeId), recruit).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- helpers

    private void send(Player player, String targetId, String units) throws Exception {
        perform(post("/api/v1/game/villages/" + player.villageId() + "/commands")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetVillageId\":\"" + targetId + "\",\"type\":\"ATTACK\",\"units\":" + units + "}"), player)
                .andExpect(status().isCreated());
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

    private void give(String villageId, UnitType unit, int amount) {
        GameVillage village = villageRepository.findById(UUID.fromString(villageId)).orElseThrow();
        village.getUnits().put(unit, amount);
        village.getBuildings().put(BuildingType.HOMESTEAD, 30);
        villageRepository.save(village);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, Player player) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + player.token()));
    }

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }
}
