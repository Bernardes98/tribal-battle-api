package com.tribalbattle.tribal_battle_api.game;

import com.sun.net.httpserver.HttpServer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.push.QueueWatcher;
import com.tribalbattle.tribal_battle_api.push.WebPushCrypto;
import org.junit.jupiter.api.AfterEach;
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

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
class PushIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private GameIntegrationTest.MutableClock clock;

    @Autowired
    private GameVillageRepository villageRepository;

    @Autowired
    private QueueWatcher queueWatcher;

    record Player(String token, String worldId, String playerId, String villageId, String name) {
    }

    record Received(String path, String authorization, String urgency, String encoding, byte[] body) {
    }

    private HttpServer server;
    private final BlockingQueue<Received> received = new LinkedBlockingQueue<>();
    private final AtomicInteger answer = new AtomicInteger(201);

    @BeforeEach
    void startPushService() throws Exception {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/push/", exchange -> {
            received.add(new Received(exchange.getRequestURI().getPath(), exchange.getRequestHeaders().getFirst("Authorization"),
                    exchange.getRequestHeaders().getFirst("Urgency"), exchange.getRequestHeaders().getFirst("Content-Encoding"),
                    exchange.getRequestBody().readAllBytes()));
            exchange.sendResponseHeaders(answer.get(), -1);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopPushService() {
        server.stop(0);
    }

    @Test
    void notificationsReachThePlayersPhone() throws Exception {
        String publicKey = json(mockMvc.perform(get("/api/v1/push/config")).andExpect(status().isOk())).get("publicKey").asText();
        assertThat(WebPushCrypto.unb64(publicKey)).hasSize(65);

        Player defender = newPlayer("pdef");
        Player attacker = newPlayer("patk");
        KeyPair phone = WebPushCrypto.newKeyPair();
        byte[] p256dh = WebPushCrypto.rawPublic((ECPublicKey) phone.getPublic());
        byte[] auth = WebPushCrypto.randomBytes(16);
        String endpoint = "http://localhost:" + server.getAddress().getPort() + "/push/" + UUID.randomUUID();

        // Only real push services: never an address a player made up.
        subscribe(defender, "https://evil.example.com/steal", p256dh, auth)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PUSH_BAD_ENDPOINT"));
        subscribe(defender, endpoint, new byte[]{1, 2, 3}, auth)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PUSH_BAD_KEYS"));
        subscribe(defender, endpoint, p256dh, auth).andExpect(status().isNoContent());
        JsonNode status = json(perform(get("/api/v1/push"), defender));
        assertThat(status.get("devices")).hasSize(1);
        assertThat(status.get("preferences").get("attacks").asBoolean()).isTrue();

        // The test button: an encrypted message, signed with the server's VAPID key.
        perform(post("/api/v1/push/test"), defender).andExpect(status().isOk()).andExpect(jsonPath("$.devices").value(1));
        Received test = next();
        assertThat(test.encoding()).isEqualTo("aes128gcm");
        assertThat(test.authorization()).startsWith("vapid t=").endsWith("k=" + publicKey);
        String jwt = test.authorization().substring("vapid t=".length(), test.authorization().indexOf(", k="));
        assertThat(WebPushCrypto.verifyJwt(jwt, WebPushCrypto.publicKey(WebPushCrypto.unb64(publicKey)))).isTrue();
        String claims = new String(WebPushCrypto.unb64(jwt.split("\\.")[1]), StandardCharsets.UTF_8);
        assertThat(claims).contains("\"aud\":\"http://localhost:" + server.getAddress().getPort() + "\"");
        JsonNode message = open(test, phone, p256dh, auth);
        assertThat(message.get("title").asText()).isEqualTo("Tribal Battle");
        assertThat(message.get("kind").asText()).isEqualTo("TEST");

        // An attack on the way.
        GameVillage village = village(attacker);
        village.getUnits().put(UnitType.RAIDER, 20);
        villageRepository.save(village);
        String attack = "{\"targetVillageId\":\"" + defender.villageId() + "\",\"type\":\"ATTACK\",\"units\":{\"RAIDER\":10}}";
        perform(post("/api/v1/game/villages/" + attacker.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON).content(attack), attacker)
                .andExpect(status().isCreated());
        Received incoming = next();
        assertThat(incoming.urgency()).isEqualTo("high");
        message = open(incoming, phone, p256dh, auth);
        assertThat(message.get("title").asText()).isEqualTo("Ataque chegando!");
        assertThat(message.get("body").asText()).contains(attacker.name()).contains("horário de Brasília");
        assertThat(message.get("url").asText()).isEqualTo("/aldeia/" + defender.villageId() + "/praca");

        // Turned off: no message for the next attack.
        perform(put("/api/v1/push/preferences").contentType(MediaType.APPLICATION_JSON)
                .content("{\"attacks\":false,\"builds\":true,\"recruits\":true,\"messages\":true,\"support\":true}"), defender)
                .andExpect(status().isOk()).andExpect(jsonPath("$.preferences.attacks").value(false));
        perform(post("/api/v1/game/villages/" + attacker.villageId() + "/commands").contentType(MediaType.APPLICATION_JSON).content(attack), attacker)
                .andExpect(status().isCreated());
        assertThat(received.poll(1500, TimeUnit.MILLISECONDS)).isNull();

        // A private message.
        perform(post("/api/v1/game/worlds/" + attacker.worldId() + "/messages").contentType(MediaType.APPLICATION_JSON)
                .content("{\"to\":[\"" + defender.name() + "\"],\"subject\":\"Paz?\",\"body\":\"Vamos conversar.\"}"), attacker)
                .andExpect(status().isCreated());
        message = open(next(), phone, p256dh, auth);
        assertThat(message.get("title").asText()).isEqualTo("Mensagem de " + attacker.name());
        assertThat(message.get("body").asText()).isEqualTo("Paz?");
        assertThat(message.get("url").asText()).isEqualTo("/mundo/" + defender.worldId() + "?ir=mensagens");

        // A construction finishing while the player is away.
        perform(post("/api/v1/game/villages/" + defender.villageId() + "/build").contentType(MediaType.APPLICATION_JSON)
                .content("{\"building\":\"HALL\"}"), defender).andExpect(status().isOk());
        assertThat(queueWatcher.scan(clock.instant(), Duration.ofDays(1))).isGreaterThanOrEqualTo(1);
        assertThat(queueWatcher.deliverDue(clock.instant())).isZero();
        clock.advance(Duration.ofHours(6));
        assertThat(queueWatcher.deliverDue(clock.instant())).isEqualTo(1);
        message = open(next(), phone, p256dh, auth);
        assertThat(message.get("title").asText()).isEqualTo("Construção pronta");
        assertThat(message.get("body").asText()).contains("nível 2");

        // A cancelled construction says nothing.
        perform(post("/api/v1/game/villages/" + defender.villageId() + "/build").contentType(MediaType.APPLICATION_JSON)
                .content("{\"building\":\"HALL\"}"), defender).andExpect(status().isOk());
        queueWatcher.scan(clock.instant(), Duration.ofDays(1));
        String orderId = json(perform(get("/api/v1/game/villages/" + defender.villageId()), defender)).get("buildQueue").get(0).get("id").asText();
        perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
                "/api/v1/game/villages/" + defender.villageId() + "/build/" + orderId), defender).andExpect(status().isOk());
        clock.advance(Duration.ofHours(6));
        assertThat(queueWatcher.deliverDue(clock.instant())).isZero();

        // The phone removed the permission: the push service answers 410 and the device is forgotten.
        answer.set(410);
        perform(post("/api/v1/push/test"), defender).andExpect(jsonPath("$.devices").value(0));
        assertThat(json(perform(get("/api/v1/push"), defender)).get("devices")).isEmpty();
    }

    // ------------------------------------------------------------- helpers

    private Received next() throws InterruptedException {
        Received r = received.poll(5, TimeUnit.SECONDS);
        assertThat(r).as("a push message").isNotNull();
        return r;
    }

    private JsonNode open(Received r, KeyPair phone, byte[] p256dh, byte[] auth) {
        byte[] plain = WebPushCrypto.decrypt(r.body(), (ECPrivateKey) phone.getPrivate(), p256dh, auth);
        return objectMapper.readTree(new String(plain, StandardCharsets.UTF_8));
    }

    private ResultActions subscribe(Player player, String endpoint, byte[] p256dh, byte[] auth) throws Exception {
        return perform(post("/api/v1/push/subscriptions").header(HttpHeaders.USER_AGENT, "Mozilla/5.0 (Linux; Android 14) Chrome/130.0 Mobile")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"endpoint\":\"" + endpoint + "\",\"keys\":{\"p256dh\":\"" + WebPushCrypto.b64(p256dh) + "\",\"auth\":\""
                        + WebPushCrypto.b64(auth) + "\"}}"), player);
    }

    private GameVillage village(Player player) {
        return villageRepository.findById(UUID.fromString(player.villageId())).orElseThrow();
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
