package com.tribalbattle.tribal_battle_api.auth.mail;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

@Service
@RequiredArgsConstructor
public class SmtpAccountMailer implements AccountMailer {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")
            .withZone(ZoneId.of("America/Sao_Paulo"));

    private final JavaMailSender mailSender;

    @Value("${app.mail.from:no-reply@localhost}")
    private String from;

    @Value("${app.frontend-base-url:http://localhost:5173}")
    private String frontendBaseUrl;

    @Override
    public void sendEmailVerification(String email, String displayName, String rawToken) {
        String url = UriComponentsBuilder.fromUriString(frontendBaseUrl)
                .path("/confirmar-email")
                .queryParam("token", rawToken)
                .build().encode().toUriString();
        send(email, "Confirme seu e-mail no Tribal Battle",
                "Olá, " + displayName + "!\n\n"
                        + "Para confirmar seu e-mail e começar a jogar, abra o link abaixo:\n\n"
                        + url + "\n\n"
                        + "O link vale por 48 horas. Se você não criou uma conta no Tribal Battle, ignore este e-mail.");
    }

    @Override
    public void sendNewDeviceAlert(String email, String displayName, String device, Instant when) {
        String url = UriComponentsBuilder.fromUriString(frontendBaseUrl).path("/conta").build().toUriString();
        send(email, "Novo acesso à sua conta do Tribal Battle",
                "Olá, " + displayName + "!\n\n"
                        + "Sua conta entrou de um aparelho novo:\n\n"
                        + "  " + device + "\n"
                        + "  " + WHEN.format(when) + " (horário de Brasília)\n\n"
                        + "Se foi você, não precisa fazer nada.\n\n"
                        + "Se não foi, troque sua senha e encerre as outras sessões em:\n" + url + "\n\n"
                        + "Para mais proteção, ligue a verificação em duas etapas na mesma página.");
    }

    private void send(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        mailSender.send(message);
    }
}
