package com.bracco.ledgerflow.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class VerificationEmailService {

    private final JavaMailSender mailSender;
    private final String from;
    private final String frontendUrl;

    public VerificationEmailService(
            JavaMailSender mailSender,
            @Value("${app.mail.from}") String from,
            @Value("${app.frontend.url}") String frontendUrl) {

        this.mailSender = mailSender;
        this.from = from;
        this.frontendUrl = frontendUrl;
    }

    public void sendVerificationEmail(String email, String token) {

        String verificationUrl = UriComponentsBuilder
                .fromUriString(frontendUrl)
                .path("/verify-email")
                .queryParam("token", token)
                .build()
                .encode()
                .toUriString();

        SimpleMailMessage message = new SimpleMailMessage();

        message.setFrom(from);
        message.setTo(email);
        message.setSubject("Confirme seu e-mail - LedgerFlow");

        message.setText("""
                Olá!

                Recebemos uma solicitação de cadastro no LedgerFlow.

                Para confirmar seu endereço de e-mail, acesse o link:

                %s

                Este link é pessoal e possui prazo de validade.

                Se você não solicitou esse cadastro, ignore esta mensagem.

                LedgerFlow
                """.formatted(verificationUrl));

        mailSender.send(message);
    }
}
