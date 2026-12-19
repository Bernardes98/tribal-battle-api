package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.auth.mail.AccountMailer;
import com.tribalbattle.tribal_battle_api.auth.security.Totp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(GameIntegrationTest.ClockConfig.class)
@TestPropertySource(properties = "app.auth.require-email-verification=true")
class AccountSecurityIntegrationTest {

    private static final String CHROME_WINDOWS =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AccountMailer mailer;

    @Test
    void newAccountsConfirmTheirEmailBeforePlaying() throws Exception {
        String email = "conf-" + suffix() + "@example.com";
        String token = register(email, "dev-a");
        assertThat(json(authed(get("/api/v1/auth/me"), token)).get("emailVerified").asBoolean()).isFalse();
        String worldId = json(authed(get("/api/v1/game/worlds"), token)).get(0).get("id").asText();
        authed(post("/api/v1/game/worlds/" + worldId + "/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"Conf" + suffix() + "\"}"), token)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));

        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer, timeout(3000)).sendEmailVerification(eq(email), any(), link.capture());
        authed(post("/api/v1/auth/email/resend"), token)
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("EMAIL_RESEND_TOO_SOON"));

        verifyEmail("nao-existe").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("EMAIL_TOKEN_INVALID"));
        verifyEmail(link.getValue()).andExpect(status().isOk());
        verifyEmail(link.getValue()).andExpect(status().isBadRequest());
        assertThat(json(authed(get("/api/v1/auth/me"), token)).get("emailVerified").asBoolean()).isTrue();
        authed(post("/api/v1/game/worlds/" + worldId + "/join").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"Conf" + suffix() + "\"}"), token)
                .andExpect(status().isCreated());
        authed(post("/api/v1/auth/email/resend"), token)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EMAIL_ALREADY_VERIFIED"));
    }

    @Test
    void twoStepVerificationGuardsTheSignIn() throws Exception {
        String email = "otp-" + suffix() + "@example.com";
        String token = register(email, "dev-otp");
        JsonNode setup = json(authed(post("/api/v1/auth/2fa/setup"), token).andExpect(status().isOk()));
        String secret = setup.get("secret").asText();
        assertThat(setup.get("otpauthUrl").asText()).startsWith("otpauth://totp/Tribal%20Battle:").contains("secret=" + secret);

        authed(post("/api/v1/auth/2fa/enable").contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"000000\"}"), token)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("TWO_FACTOR_INVALID"));
        JsonNode codes = json(authed(post("/api/v1/auth/2fa/enable").contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + Totp.codeAt(secret, Instant.now()) + "\"}"), token).andExpect(status().isOk()));
        assertThat(codes.get("codes").size()).isEqualTo(8);
        String recovery = codes.get("codes").get(0).asText();
        assertThat(recovery).matches("[A-Z0-9]{4}-[A-Z0-9]{4}");
        JsonNode state = json(authed(get("/api/v1/auth/security"), token));
        assertThat(state.get("twoFactorEnabled").asBoolean()).isTrue();
        assertThat(state.get("recoveryCodesLeft").asLong()).isEqualTo(8);

        login(email, null, "dev-otp").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TWO_FACTOR_REQUIRED"));
        login(email, "123456", "dev-otp").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TWO_FACTOR_INVALID"));
        login(email, Totp.codeAt(secret, Instant.now()), "dev-otp").andExpect(status().isOk());
        // A recovery code works once, typed in any case.
        login(email, recovery.toLowerCase(), "dev-otp").andExpect(status().isOk());
        login(email, recovery, "dev-otp").andExpect(status().isUnauthorized());
        assertThat(json(authed(get("/api/v1/auth/security"), token)).get("recoveryCodesLeft").asLong()).isEqualTo(7);

        authed(post("/api/v1/auth/2fa/disable").contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"errada123\",\"code\":\"" + Totp.codeAt(secret, Instant.now()) + "\"}"), token)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PASSWORD_INCORRECT"));
        authed(post("/api/v1/auth/2fa/disable").contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"password123\",\"code\":\"" + Totp.codeAt(secret, Instant.now()) + "\"}"), token)
                .andExpect(status().isOk());
        login(email, null, "dev-otp").andExpect(status().isOk());
    }

    @Test
    void signingInFromANewDeviceWarnsTheOwner() throws Exception {
        String email = "dev-" + suffix() + "@example.com";
        register(email, "dev-home");
        login(email, null, "dev-home").andExpect(status().isOk());
        verify(mailer, after(500).never()).sendNewDeviceAlert(eq(email), any(), any(), any());

        login(email, null, "dev-elsewhere").andExpect(status().isOk());
        verify(mailer, timeout(3000)).sendNewDeviceAlert(eq(email), any(), eq("Chrome no Windows"), any());
    }

    // ---------------------------------------------------------------- helpers

    private String register(String email, String device) throws Exception {
        return json(mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .header("X-Device-Id", device).header(HttpHeaders.USER_AGENT, CHROME_WINDOWS)
                .content("{\"displayName\":\"Seguro\",\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andExpect(status().isCreated())).get("token").asText();
    }

    private ResultActions login(String email, String code, String device) throws Exception {
        String body = "{\"email\":\"" + email + "\",\"password\":\"password123\""
                + (code == null ? "" : ",\"code\":\"" + code + "\"") + "}";
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .header("X-Device-Id", device).header(HttpHeaders.USER_AGENT, CHROME_WINDOWS).content(body));
    }

    private ResultActions verifyEmail(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/email/verify").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}"));
    }

    private ResultActions authed(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
