package com.tribalbattle.tribal_battle_api.auth.mail;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

@Service
@RequiredArgsConstructor
public class SmtpPasswordResetMailer implements PasswordResetMailer {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:no-reply@localhost}")
    private String from;

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Override
    public void sendPasswordReset(
            String email,
            String displayName,
            String rawToken
    ) {
        String resetUrl = UriComponentsBuilder
                .fromUriString(frontendBaseUrl)
                .path("/redefinir-senha")
                .queryParam("token", rawToken)
                .build()
                .encode()
                .toUriString();

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Redefinir sua senha do Tribal Battle");
        message.setText(
                "Olá, " + displayName + "!\n\n" +
                "Para criar uma senha nova no Tribal Battle, abra o link abaixo:\n\n" +
                resetUrl + "\n\n" +
                "Se você não pediu a troca de senha, ignore este e-mail."
        );

        mailSender.send(message);
    }
}
