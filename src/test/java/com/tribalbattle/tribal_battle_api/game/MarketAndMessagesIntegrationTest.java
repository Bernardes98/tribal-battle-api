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
class MarketAndMessagesIntegrationTest {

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
    void merchantsCarryResourcesAndWalkBack() throws Exception {
        Player sender = newPlayer("send");
        Player receiver = newPlayer("recv");
        equip(sender.villageId(), 5);
        equip(receiver.villageId(), 5);

        perform(get(market(sender)), sender)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.merchantsTotal").value(3))
                .andExpect(jsonPath("$.merchantsAvailable").value(3));

        perform(post(market(sender) + "/transports").contentType(MediaType.APPLICATION_JSON)
                .content(cargo(sender.villageId(), 100, 0, 0)), sender)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_TARGET"));

        long receiverWood = wood(receiver);
        JsonNode sent = json(perform(post(market(sender) + "/transports").contentType(MediaType.APPLICATION_JSON)
                .content(cargo(receiver.villageId(), 2500, 0, 0)), sender)
                .andExpect(status().isOk()));
        assertThat(sent.get("merchantsAvailable").asInt()).isZero();
        assertThat(sent.get("transports").get(0).get("direction").asText()).isEqualTo("OUTBOUND");
        assertThat(wood(sender)).isEqualTo(2500);

        perform(post(market(sender) + "/transports").contentType(MediaType.APPLICATION_JSON)
                .content(cargo(receiver.villageId(), 0, 10, 0)), sender)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOT_ENOUGH_MERCHANTS"));

        JsonNode incoming = json(perform(get(market(receiver)), receiver));
        assertThat(incoming.get("transports").get(0).get("direction").asText()).isEqualTo("INCOMING");

        Instant arrives = Instant.parse(sent.get("transports").get(0).get("arrivesAt").asText());
        clock.advance(Duration.between(clock.instant(), arrives).plusSeconds(1));
        // Mines kept producing while the merchants travelled.
        assertThat(wood(receiver)).isGreaterThanOrEqualTo(receiverWood + 2500);
        JsonNode reports = json(perform(get("/api/v1/game/worlds/" + receiver.worldId() + "/reports"), receiver));
        assertThat(reports.get("reports").get(0).get("kind").asText()).isEqualTo("RESOURCES_RECEIVED");

        JsonNode back = json(perform(get(market(sender)), sender));
        assertThat(back.get("transports").get(0).get("direction").asText()).isEqualTo("RETURNING");
        assertThat(back.get("merchantsAvailable").asInt()).isZero();
        assertThat(json(perform(get(market(receiver)), receiver)).get("transports").size()).isZero();

        Instant sentAt = Instant.parse(sent.get("transports").get(0).get("sentAt").asText());
        clock.advance(Duration.between(sentAt, arrives).plusSeconds(1));
        perform(get(market(sender)), sender)
                .andExpect(jsonPath("$.transports.length()").value(0))
                .andExpect(jsonPath("$.merchantsAvailable").value(3));
    }

    @Test
    void offersReserveGoodsAndTradesSwapResources() throws Exception {
        Player seller = newPlayer("seller");
        Player buyer = newPlayer("buyer");
        equip(seller.villageId(), 5);
        equip(buyer.villageId(), 5);

        perform(post(market(seller) + "/offers").contentType(MediaType.APPLICATION_JSON)
                .content(offer("WOOD", 1000, "STONE", 3000)), seller)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RATIO"));

        JsonNode created = json(perform(post(market(seller) + "/offers").contentType(MediaType.APPLICATION_JSON)
                .content(offer("WOOD", 1000, "STONE", 1500)), seller)
                .andExpect(status().isOk()));
        assertThat(created.get("merchantsAvailable").asInt()).isEqualTo(2);
        assertThat(created.get("myOffers").size()).isEqualTo(1);
        assertThat(wood(seller)).isEqualTo(4000);
        String offerId = created.get("myOffers").get(0).get("id").asText();

        // A second offer is withdrawn: goods come back.
        JsonNode second = json(perform(post(market(seller) + "/offers").contentType(MediaType.APPLICATION_JSON)
                .content(offer("IRON", 500, "WOOD", 500)), seller));
        String secondId = null;
        for (JsonNode o : second.get("myOffers")) {
            if (o.get("offerResource").asText().equals("IRON")) {
                secondId = o.get("id").asText();
            }
        }
        perform(delete(market(seller) + "/offers/" + secondId), seller)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myOffers.length()").value(1))
                .andExpect(jsonPath("$.myOffers[0].id").value(offerId));

        JsonNode offers = json(perform(get(market(buyer) + "/offers"), buyer));
        boolean listed = false;
        for (JsonNode o : offers) {
            listed |= o.get("id").asText().equals(offerId);
        }
        assertThat(listed).isTrue();

        perform(post(market(seller) + "/offers/" + offerId + "/accept"), seller)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OWN_OFFER"));

        JsonNode accepted = json(perform(post(market(buyer) + "/offers/" + offerId + "/accept"), buyer)
                .andExpect(status().isOk()));
        assertThat(accepted.get("merchantsAvailable").asInt()).isEqualTo(1);
        assertThat(stone(buyer)).isEqualTo(3500);
        perform(post(market(buyer) + "/offers/" + offerId + "/accept"), buyer)
                .andExpect(status().isNotFound());
        perform(get(market(seller)), seller)
                .andExpect(jsonPath("$.myOffers.length()").value(0))
                .andExpect(jsonPath("$.transports[0].trade").value(true));

        clock.advance(Duration.ofDays(3));
        assertThat(stone(seller)).isGreaterThanOrEqualTo(6500);
        assertThat(wood(buyer)).isGreaterThanOrEqualTo(6000);
        JsonNode sellerReports = json(perform(get("/api/v1/game/worlds/" + seller.worldId() + "/reports"), seller));
        assertThat(sellerReports.get("reports").get(0).get("kind").asText()).isEqualTo("TRADE_RECEIVED");
        perform(get(market(seller)), seller).andExpect(jsonPath("$.merchantsAvailable").value(3));
    }

    @Test
    void noMarketNoMerchants() throws Exception {
        Player player = newPlayer("nomarket");
        Player other = newPlayer("other");
        perform(post(market(player) + "/transports").contentType(MediaType.APPLICATION_JSON)
                .content(cargo(other.villageId(), 10, 0, 0)), player)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_MARKET"));
    }

    @Test
    void privateConversations() throws Exception {
        Player ana = newPlayer("ana");
        Player bia = newPlayer("bia");
        Player caio = newPlayer("caio");
        Player stranger = newPlayer("stranger");
        String messages = "/api/v1/game/worlds/" + ana.worldId() + "/messages";

        perform(post(messages).contentType(MediaType.APPLICATION_JSON)
                .content(newThread(new String[]{ana.name()}, "Oi", "Só eu")), ana)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NO_RECIPIENTS"));
        perform(post(messages).contentType(MediaType.APPLICATION_JSON)
                .content(newThread(new String[]{"ninguem-" + UUID.randomUUID()}, "Oi", "Alô")), ana)
                .andExpect(status().isNotFound());

        JsonNode thread = json(perform(post(messages).contentType(MediaType.APPLICATION_JSON)
                .content(newThread(new String[]{bia.name(), caio.name()}, "Aliança", "Vamos juntos?")), ana)
                .andExpect(status().isCreated()));
        String threadId = thread.get("id").asText();
        assertThat(thread.get("participants").size()).isEqualTo(3);

        perform(get("/api/v1/game/worlds/" + bia.worldId() + "/unread"), bia).andExpect(jsonPath("$.messages").value(1));
        perform(get("/api/v1/game/worlds/" + ana.worldId() + "/unread"), ana).andExpect(jsonPath("$.messages").value(0));
        perform(get("/api/v1/game/messages/" + threadId), bia)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].body").value("Vamos juntos?"));
        perform(get("/api/v1/game/worlds/" + bia.worldId() + "/unread"), bia).andExpect(jsonPath("$.messages").value(0));
        perform(get("/api/v1/game/messages/" + threadId), stranger).andExpect(status().isNotFound());

        clock.advance(Duration.ofMinutes(1));
        perform(post("/api/v1/game/messages/" + threadId + "/replies").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Fechado!\"}"), bia)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages.length()").value(2));
        JsonNode anaList = json(perform(get(messages), ana));
        assertThat(anaList.get("unread").asInt()).isEqualTo(1);
        assertThat(anaList.get("threads").get(0).get("unread").asBoolean()).isTrue();

        // Archived until someone writes again
        perform(delete("/api/v1/game/messages/" + threadId), ana).andExpect(status().isNoContent());
        assertThat(json(perform(get(messages), ana)).get("threads").size()).isZero();
        clock.advance(Duration.ofMinutes(1));
        perform(post("/api/v1/game/messages/" + threadId + "/replies").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Estou dentro\"}"), caio)
                .andExpect(status().isOk());
        JsonNode again = json(perform(get(messages), ana));
        assertThat(again.get("threads").size()).isEqualTo(1);
        assertThat(again.get("unread").asInt()).isEqualTo(1);
    }

    @Test
    void tribeForumIsForMembersOnly() throws Exception {
        Player founder = newPlayer("forumf");
        Player member = newPlayer("forumm");
        Player outsider = newPlayer("forumo");
        String suffix = UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        String tribeId = json(perform(post("/api/v1/game/worlds/" + founder.worldId() + "/tribes")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Forum " + suffix + "\",\"tag\":\"F" + suffix + "\"}"), founder)
                .andExpect(status().isCreated())).get("id").asText();
        perform(post("/api/v1/game/tribes/" + tribeId + "/invites").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"" + member.name() + "\"}"), founder)
                .andExpect(status().isCreated());
        String inviteId = json(perform(get("/api/v1/game/worlds/" + member.worldId() + "/tribe"), member))
                .get("invites").get(0).get("id").asText();
        perform(post("/api/v1/game/invites/" + inviteId + "/accept"), member).andExpect(status().isOk());

        String forum = "/api/v1/game/tribes/" + tribeId + "/forum";
        JsonNode topic = json(perform(post(forum).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Plano de ataque\",\"body\":\"Alvo: aldeia 500|500\"}"), member)
                .andExpect(status().isCreated()));
        String topicId = topic.get("id").asText();
        assertThat(topic.get("canDelete").asBoolean()).isTrue();

        perform(get(forum), outsider).andExpect(status().isNotFound());
        perform(get("/api/v1/game/forum/" + topicId), outsider).andExpect(status().isNotFound());

        clock.advance(Duration.ofMinutes(1));
        perform(post("/api/v1/game/forum/" + topicId + "/posts").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"Eu levo os aríetes\"}"), founder)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.posts.length()").value(2))
                .andExpect(jsonPath("$.canDelete").value(true));
        perform(get(forum), member)
                .andExpect(jsonPath("$[0].posts").value(2))
                .andExpect(jsonPath("$[0].title").value("Plano de ataque"));

        // A plain member cannot delete someone else's topic
        String founderTopic = json(perform(post(forum).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"Regras\",\"body\":\"Sejam ativos\"}"), founder)).get("id").asText();
        perform(delete("/api/v1/game/forum/" + founderTopic), member).andExpect(status().isConflict());
        perform(delete("/api/v1/game/forum/" + topicId), founder).andExpect(status().isNoContent());
        perform(get(forum), member).andExpect(jsonPath("$.length()").value(1));

        // Disbanding removes the forum with it
        perform(delete("/api/v1/game/tribes/" + tribeId), founder).andExpect(status().isNoContent());
        perform(get("/api/v1/game/forum/" + founderTopic), founder).andExpect(status().isNotFound());
    }

    // ------------------------------------------------------------- helpers

    private void equip(String villageId, int marketLevel) {
        GameVillage village = villageRepository.findById(UUID.fromString(villageId)).orElseThrow();
        village.getBuildings().put(BuildingType.MARKET, marketLevel);
        village.getBuildings().put(BuildingType.WAREHOUSE, 20);
        village.setWood(5000.0);
        village.setStone(5000.0);
        village.setIron(5000.0);
        village.setResourcesUpdatedAt(clock.instant());
        villageRepository.save(village);
    }

    private long wood(Player player) throws Exception {
        return json(perform(get("/api/v1/game/villages/" + player.villageId()), player)).get("resources").get("wood").asLong();
    }

    private long stone(Player player) throws Exception {
        return json(perform(get("/api/v1/game/villages/" + player.villageId()), player)).get("resources").get("stone").asLong();
    }

    private static String market(Player player) {
        return "/api/v1/game/villages/" + player.villageId() + "/market";
    }

    private static String cargo(String target, long wood, long stone, long iron) {
        return "{\"targetVillageId\":\"" + target + "\",\"wood\":" + wood + ",\"stone\":" + stone + ",\"iron\":" + iron + "}";
    }

    private static String offer(String give, long amount, String want, long wantAmount) {
        return "{\"offerResource\":\"" + give + "\",\"offerAmount\":" + amount
                + ",\"wantResource\":\"" + want + "\",\"wantAmount\":" + wantAmount + "}";
    }

    private static String newThread(String[] to, String subject, String body) {
        return "{\"to\":[\"" + String.join("\",\"", to) + "\"],\"subject\":\"" + subject + "\",\"body\":\"" + body + "\"}";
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

    private JsonNode json(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString());
    }
}
