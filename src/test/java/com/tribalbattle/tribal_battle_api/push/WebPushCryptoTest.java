package com.tribalbattle.tribal_battle_api.push;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;

import static com.tribalbattle.tribal_battle_api.push.WebPushCrypto.b64;
import static com.tribalbattle.tribal_battle_api.push.WebPushCrypto.unb64;
import static org.assertj.core.api.Assertions.assertThat;

class WebPushCryptoTest {

    /** The worked example of RFC 8291, appendix A. */
    @Test
    void matchesTheRfcExample() {
        byte[] plaintext = unb64("V2hlbiBJIGdyb3cgdXAsIEkgd2FudCB0byBiZSBhIHdhdGVybWVsb24");
        byte[] asPublic = unb64("BP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A8");
        byte[] asPrivate = unb64("yfWPiYE-n46HLnH0KqZOF1fJJU3MYrct3AELtAQ-oRw");
        byte[] uaPublic = unb64("BCVxsr7N_eNgVRqvHtD0zTZsEc6-VV-JvLexhqUzORcxaOzi6-AYWXvTBHm4bjyPjs7Vd8pZGH6SRpkNtoIAiw4");
        byte[] uaPrivate = unb64("q1dXpw3UpT5VOmu_cf_v6ih07Aems3njxI-JWgLcM94");
        byte[] salt = unb64("DGv6ra1nlYgDCS1FRnbzlw");
        byte[] auth = unb64("BTBZMqHH6r4Tts7J_aSIgg");

        KeyPair sender = new KeyPair(WebPushCrypto.publicKey(asPublic), WebPushCrypto.privateKey(asPrivate));
        byte[] body = WebPushCrypto.encrypt(plaintext, uaPublic, auth, sender, salt);
        assertThat(b64(body)).isEqualTo("DGv6ra1nlYgDCS1FRnbzlwAAEABBBP4z9KsN6nGRTbVYI_c7VJSPQTBtkgcy27mlmlMoZIIgDll6e3vCYLocInmYWAmS6TlzAC8wEqKK6PBru3jl7A_yl95bQpu6cVPTpK4Mqgkf1CXztLVBSt2Ks3oZwbuwXPXLWyouBWLVWGNWQexSgSxsj_Qulcy4a-fN");
        assertThat(WebPushCrypto.decrypt(body, WebPushCrypto.privateKey(uaPrivate), uaPublic, auth)).isEqualTo(plaintext);
    }

    @Test
    void roundTripsAndSigns() {
        KeyPair browser = WebPushCrypto.newKeyPair();
        byte[] uaPublic = WebPushCrypto.rawPublic((ECPublicKey) browser.getPublic());
        byte[] auth = WebPushCrypto.randomBytes(16);
        byte[] message = "{\"title\":\"Ataque chegando!\"}".getBytes(StandardCharsets.UTF_8);
        byte[] body = WebPushCrypto.encrypt(message, uaPublic, auth);
        assertThat(WebPushCrypto.decrypt(body, (ECPrivateKey) browser.getPrivate(), uaPublic, auth)).isEqualTo(message);

        KeyPair vapid = WebPushCrypto.newKeyPair();
        byte[] vapidPublic = WebPushCrypto.rawPublic((ECPublicKey) vapid.getPublic());
        // Keys survive the trip to text and back, as they do through environment variables.
        ECPrivateKey reloaded = WebPushCrypto.privateKey(unb64(b64(WebPushCrypto.rawPrivate((ECPrivateKey) vapid.getPrivate()))));
        String header = WebPushCrypto.vapidHeader("https://push.example.com", "mailto:admin@example.com", reloaded, vapidPublic, 2_000_000_000L);
        String jwt = header.substring("vapid t=".length(), header.indexOf(", k="));
        assertThat(header).endsWith("k=" + b64(vapidPublic));
        assertThat(WebPushCrypto.verifyJwt(jwt, WebPushCrypto.publicKey(vapidPublic))).isTrue();
        assertThat(WebPushCrypto.verifyJwt(jwt, (ECPublicKey) WebPushCrypto.newKeyPair().getPublic())).isFalse();
    }
}
