package com.tribalbattle.tribal_battle_api.auth.service;

import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.RecoveryCodes;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.SecurityStatus;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.TwoFactorSetup;
import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.auth.entity.EmailVerificationToken;
import com.tribalbattle.tribal_battle_api.auth.entity.LoginDevice;
import com.tribalbattle.tribal_battle_api.auth.entity.RecoveryCode;
import com.tribalbattle.tribal_battle_api.auth.exception.AuthException;
import com.tribalbattle.tribal_battle_api.auth.mail.AccountMailer;
import com.tribalbattle.tribal_battle_api.auth.repository.AppUserRepository;
import com.tribalbattle.tribal_battle_api.auth.repository.EmailVerificationTokenRepository;
import com.tribalbattle.tribal_battle_api.auth.repository.LoginDeviceRepository;
import com.tribalbattle.tribal_battle_api.auth.repository.RecoveryCodeRepository;
import com.tribalbattle.tribal_battle_api.auth.security.Totp;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * E-mail confirmation, two-step verification and new-device alerts.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountSecurityService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int RECOVERY_CODES = 8;
    private static final Duration VERIFICATION_LIFETIME = Duration.ofHours(48);
    private static final Duration RESEND_WAIT = Duration.ofSeconds(60);

    /** Mail goes out on its own thread, so a slow mail server never holds up a sign-in. */
    private static final ExecutorService MAIL = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "account-mail");
        thread.setDaemon(true);
        return thread;
    });

    private final AppUserRepository userRepository;
    private final EmailVerificationTokenRepository verificationTokens;
    private final RecoveryCodeRepository recoveryCodes;
    private final LoginDeviceRepository devices;
    private final AccountMailer mailer;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.auth.require-email-verification:false}")
    private boolean requireEmailVerification;

    @Value("${app.multi-account.salt:tribal-battle-traces}")
    private String salt;

    // ---------------------------------------------------------------- status

    @Transactional(readOnly = true)
    public SecurityStatus status(AppUser user) {
        return new SecurityStatus(
                user.getEmail(),
                user.getEmailVerifiedAt() != null,
                requireEmailVerification,
                user.isTwoFactorEnabled(),
                user.isTwoFactorEnabled() ? recoveryCodes.countByUserId(user.getId()) : 0);
    }

    // ------------------------------------------------------ e-mail confirmation

    /** Sends the confirmation link to a new account. */
    @Transactional
    public void sendVerification(AppUser user) {
        verificationTokens.deleteByUserId(user.getId());
        String raw = randomToken();
        Instant now = Instant.now();
        verificationTokens.save(EmailVerificationToken.builder()
                .userId(user.getId())
                .tokenHash(sha256(raw))
                .createdAt(now)
                .expiresAt(now.plus(VERIFICATION_LIFETIME))
                .build());
        String email = user.getEmail();
        String name = user.getDisplayName();
        mail(() -> mailer.sendEmailVerification(email, name, raw));
    }

    @Transactional
    public void resendVerification(AppUser user) {
        if (user.getEmailVerifiedAt() != null) {
            throw new AuthException(HttpStatus.CONFLICT, "EMAIL_ALREADY_VERIFIED", "Seu e-mail já está confirmado.");
        }
        verificationTokens.findTopByUserIdOrderByCreatedAtDesc(user.getId())
                .filter(last -> last.getCreatedAt().isAfter(Instant.now().minus(RESEND_WAIT)))
                .ifPresent(last -> {
                    throw new AuthException(HttpStatus.TOO_MANY_REQUESTS, "EMAIL_RESEND_TOO_SOON",
                            "Acabamos de enviar um e-mail. Espere um minuto antes de pedir outro.");
                });
        sendVerification(user);
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        EmailVerificationToken token = verificationTokens.findByTokenHash(sha256(rawToken.trim()))
                .filter(found -> found.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> new AuthException(HttpStatus.BAD_REQUEST, "EMAIL_TOKEN_INVALID",
                        "Este link de confirmação expirou ou já foi usado. Peça um novo na página da sua conta."));
        AppUser user = userRepository.findById(token.getUserId()).orElseThrow(() -> new AuthException(
                HttpStatus.BAD_REQUEST, "EMAIL_TOKEN_INVALID", "Este link de confirmação não vale mais."));
        if (user.getEmailVerifiedAt() == null) {
            user.setEmailVerifiedAt(Instant.now());
            userRepository.save(user);
        }
        verificationTokens.deleteByUserId(user.getId());
    }

    /** Refuses to let an account with an unconfirmed e-mail start playing, when the server asks for it. */
    public void requireVerifiedEmail(AppUser user) {
        if (requireEmailVerification && user.getEmailVerifiedAt() == null) {
            throw new AuthException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "Confirme seu e-mail para entrar num mundo. Enviamos o link para " + user.getEmail() + ".");
        }
    }

    // --------------------------------------------------- two-step verification

    /** Checks the second step of a sign-in; does nothing when the account does not use it. */
    @Transactional
    public void checkSecondFactor(AppUser user, String code) {
        if (!user.isTwoFactorEnabled()) {
            return;
        }
        if (code == null || code.isBlank()) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "TWO_FACTOR_REQUIRED",
                    "Digite o código do seu aplicativo autenticador.");
        }
        if (!acceptsCode(user, code)) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "TWO_FACTOR_INVALID",
                    "Código incorreto. Confira o aplicativo e tente de novo.");
        }
    }

    @Transactional
    public TwoFactorSetup setUp(AppUser user) {
        if (user.isTwoFactorEnabled()) {
            throw new AuthException(HttpStatus.CONFLICT, "TWO_FACTOR_ALREADY_ON",
                    "A verificação em duas etapas já está ligada.");
        }
        String secret = Totp.newSecret();
        user.setTotpSecret(secret);
        user.setTotpEnabledAt(null);
        userRepository.save(user);
        return new TwoFactorSetup(secret, Totp.otpauthUrl(secret, user.getEmail(), "Tribal Battle"));
    }

    @Transactional
    public RecoveryCodes enable(AppUser user, String code) {
        if (user.isTwoFactorEnabled()) {
            throw new AuthException(HttpStatus.CONFLICT, "TWO_FACTOR_ALREADY_ON",
                    "A verificação em duas etapas já está ligada.");
        }
        if (user.getTotpSecret() == null) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_NOT_SET_UP",
                    "Comece pela leitura do QR code.");
        }
        if (!Totp.verify(user.getTotpSecret(), code, Instant.now())) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_INVALID",
                    "Código incorreto. Confira se o relógio do celular está certo e tente de novo.");
        }
        user.setTotpEnabledAt(Instant.now());
        userRepository.save(user);
        return new RecoveryCodes(newRecoveryCodes(user));
    }

    @Transactional
    public void disable(AppUser user, String password, String code) {
        if (!user.isTwoFactorEnabled()) {
            throw new AuthException(HttpStatus.CONFLICT, "TWO_FACTOR_OFF", "A verificação em duas etapas já está desligada.");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "PASSWORD_INCORRECT", "Senha incorreta.");
        }
        if (!acceptsCode(user, code)) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_INVALID", "Código incorreto.");
        }
        user.setTotpSecret(null);
        user.setTotpEnabledAt(null);
        userRepository.save(user);
        recoveryCodes.deleteByUserId(user.getId());
    }

    @Transactional
    public RecoveryCodes regenerateRecoveryCodes(AppUser user, String code) {
        if (!user.isTwoFactorEnabled()) {
            throw new AuthException(HttpStatus.CONFLICT, "TWO_FACTOR_OFF", "Ligue a verificação em duas etapas primeiro.");
        }
        if (!Totp.verify(user.getTotpSecret(), code, Instant.now())) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "TWO_FACTOR_INVALID", "Código incorreto.");
        }
        return new RecoveryCodes(newRecoveryCodes(user));
    }

    private boolean acceptsCode(AppUser user, String code) {
        if (Totp.verify(user.getTotpSecret(), code, Instant.now())) {
            return true;
        }
        String normalized = code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (normalized.length() != 8) {
            return false;
        }
        return recoveryCodes.findFirstByUserIdAndCodeHash(user.getId(), sha256(normalized))
                .map(found -> {
                    recoveryCodes.delete(found);
                    return true;
                })
                .orElse(false);
    }

    private List<String> newRecoveryCodes(AppUser user) {
        recoveryCodes.deleteByUserId(user.getId());
        List<String> codes = new ArrayList<>();
        for (int i = 0; i < RECOVERY_CODES; i++) {
            StringBuilder raw = new StringBuilder();
            for (int c = 0; c < 8; c++) {
                raw.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
            }
            recoveryCodes.save(RecoveryCode.builder().userId(user.getId()).codeHash(sha256(raw.toString())).build());
            codes.add(raw.substring(0, 4) + "-" + raw.substring(4));
        }
        return codes;
    }

    // ------------------------------------------------------- new-device alert

    /** Remembers the device of a sign-in and warns the owner by e-mail when it is a new one. */
    @Transactional
    public void noteSignIn(AppUser user, String userAgent) {
        HttpServletRequest request = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servlet
                ? servlet.getRequest() : null;
        String deviceId = request == null ? null : request.getHeader("X-Device-Id");
        String key = deviceId != null && !deviceId.isBlank()
                ? "id:" + deviceId.trim()
                : "ua:" + (userAgent == null ? "" : userAgent);
        String hash = sha256(salt + "|login|" + key);
        Instant now = Instant.now();
        var known = devices.findByUserIdAndDeviceHash(user.getId(), hash);
        if (known.isPresent()) {
            known.get().setLastSeen(now);
            devices.save(known.get());
            return;
        }
        boolean hadDevices = devices.existsByUserId(user.getId());
        devices.save(LoginDevice.builder().userId(user.getId()).deviceHash(hash).firstSeen(now).lastSeen(now).build());
        if (hadDevices) {
            String email = user.getEmail();
            String name = user.getDisplayName();
            String label = DeviceLabel.of(userAgent);
            mail(() -> mailer.sendNewDeviceAlert(email, name, label, now));
        }
    }

    // ---------------------------------------------------------------- helpers

    private void mail(Runnable send) {
        MAIL.execute(() -> {
            try {
                send.run();
            } catch (RuntimeException failure) {
                log.warn("Could not send account e-mail: {}", failure.getMessage());
            }
        });
    }

    private static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
