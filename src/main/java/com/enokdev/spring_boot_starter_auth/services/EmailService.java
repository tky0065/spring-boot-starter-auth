package com.enokdev.spring_boot_starter_auth.services;

import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import com.enokdev.spring_boot_starter_auth.config.AuthProperties;
import com.enokdev.spring_boot_starter_auth.exeption.EmailSendException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
public class EmailService implements IEmailService {
    /** Optionnel : sans serveur SMTP configuré (spring.mail.host), les e-mails sont journalisés et ignorés. */
    @Autowired
    private ObjectProvider<JavaMailSender> mailSender;

    @Autowired
    private TemplateEngine templateEngine;

    @Autowired
    private AuthProperties authProperties;

    @Value("${app.email.from:no-reply@localhost}")
    private String fromEmail;

    @Value("${app.base-url:http://localhost:8080}")
    private String baseUrl;

    @Value("${app.support.email:support@localhost}")
    private String supportEmail;

    @Override
    public void sendConfirmationEmail(String to, String token) {
        try {
            String confirmationUrl = baseUrl() + "/api/auth/confirm-email?token=" + token;

            Context context = new Context();
            context.setVariable("confirmationUrl", confirmationUrl);

            String content = templateEngine.process("confirmation-email", context);
            sendHtmlEmail(to, "Confirm your email", content);

            log.info("Confirmation email sent to: {}", to); // jamais l'URL : elle contient le token
        } catch (Exception e) {
            log.error("Failed to send confirmation email to: {}", to, e);
            throw new EmailSendException("Failed to send confirmation email", e);
        }
    }

    @Override
    public void sendPasswordResetEmail(String to, String token) {
        try {
            String resetUrl = resetUrl(token);

            Context context = new Context();
            context.setVariable("resetUrl", resetUrl);
            context.setVariable("token", token);
            context.setVariable("expirationHours", 24); // Durée de validité du token

            String content = templateEngine.process("reset-password-email", context);
            sendHtmlEmail(to, "Reset your password", content);

            log.info("Password reset email sent to: {}", to); // jamais l'URL : elle contient le token
        } catch (Exception e) {
            log.error("Failed to send password reset email to: {}", to, e);
            throw new EmailSendException("Failed to send password reset email", e);
        }
    }

    @Override
    public void sendAccountLockedEmail(String to) {
        try {
            Context context = new Context();
            context.setVariable("supportEmail", supportEmail);
            context.setVariable("lockTime", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
            context.setVariable("ipAddress", getCurrentIpAddress());
            context.setVariable("unlockTime", LocalDateTime.now().plusHours(24)
                    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));

            String content = templateEngine.process("account-locked-email", context);
            sendHtmlEmail(to, "Account Security Alert - Account Locked", content);

            log.info("Account locked email sent to: {}", to);
        } catch (Exception e) {
            log.error("Failed to send account locked email to: {}", to, e);
            throw new EmailSendException("Failed to send account locked email", e);
        }
    }

    /**
     * Lien vers la page cliente de réinitialisation ({@code spring-boot-starter-auth.email.reset-password-url}, défaut
     * {@code {app.base-url}/reset-password}), pas vers l'API : un lien d'e-mail est ouvert en GET, alors que
     * {@code /api/auth/reset-password} n'accepte que POST. Le token est encodé comme variable d'URI (y compris
     * {@code +}, {@code &}, {@code =}).
     */
    /** {@code app.base-url} sans {@code /} final, pour ne pas produire {@code //} dans les liens. */
    private String baseUrl() {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    private String resetUrl(String token) {
        String page = authProperties.getEmail().getResetPasswordUrl();
        if (!StringUtils.hasText(page)) {
            page = baseUrl() + "/reset-password";
        }
        return UriComponentsBuilder.fromUriString(page)
                .queryParam("token", "{token}")
                .encode()
                .buildAndExpand(token)
                .toUriString();
    }

    private void sendHtmlEmail(String to, String subject, String htmlContent) {
        JavaMailSender sender = mailSender.getIfUnique();
        if (sender == null) {
            log.warn("No JavaMailSender configured (spring.mail.host); email '{}' to {} not sent", subject, to);
            return;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom(fromEmail);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(htmlContent, true);

            sender.send(message);
            log.debug("Email sent successfully to: {}", to);
        } catch (Exception e) {
            log.error("Failed to send email to: {} - Error: {}", to, e.getMessage());
            throw new EmailSendException("Failed to send email", e);
        }
    }

    private String getCurrentIpAddress() {
        try {
            return ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes())
                    .getRequest().getRemoteAddr();
        } catch (Exception e) {
            return "Unknown";
        }
    }
}