package com.tribalbattle.tribal_battle_api.auth.mail;

import java.time.Instant;

/** E-mails about the account itself, besides the password reset. */
public interface AccountMailer {

    void sendEmailVerification(String email, String displayName, String rawToken);

    void sendNewDeviceAlert(String email, String displayName, String device, Instant when);
}
