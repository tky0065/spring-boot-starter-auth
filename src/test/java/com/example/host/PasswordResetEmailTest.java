package com.example.host;

import com.enokdev.spring_boot_starter_auth.api.IEmailService;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L'e-mail de réinitialisation pointe vers une page de l'application cliente (qui fera le {@code POST}), pas vers
 * l'endpoint {@code POST /api/auth/reset-password} : un lien d'e-mail est toujours ouvert en {@code GET}.
 * Les e-mails sont capturés par un {@link JavaMailSender} de test, sans envoi réel.
 */
class PasswordResetEmailTest {

    private static final Pattern HREF = Pattern.compile("href=\"([^\"]*)\"");

    @TestConfiguration
    static class CapturingMail {
        final List<MimeMessage> sent = new ArrayList<>();

        @Bean
        JavaMailSender capturingMailSender() {
            return new JavaMailSenderImpl() {
                @Override
                public void send(MimeMessage... mimeMessages) {
                    sent.addAll(List.of(mimeMessages));
                }
            };
        }
    }

    @Import(CapturingMail.class)
    abstract static class Base {

        @Autowired
        IEmailService emailService;

        @Autowired
        CapturingMail mail;

        @BeforeEach
        void clear() {
            mail.sent.clear();
        }

        String resetLink(String token) throws Exception {
            emailService.sendPasswordResetEmail("dave@example.com", token);
            assertThat(mail.sent).hasSize(1);
            MimeMessage message = mail.sent.get(0);
            message.saveChanges(); // fixe les Content-Type des parties, comme avant un envoi réel
            String html = html(message);
            assertThat(html).doesNotContain("/api/auth/reset-password");
            Matcher href = HREF.matcher(html);
            assertThat(href.find()).as("link in %s", html).isTrue();
            // le href est dans du HTML : & y est échappé en &amp;
            return href.group(1).replace("&amp;", "&");
        }
    }

    @Nested
    @SpringBootTest
    class DefaultUrl extends Base {

        @Test
        void linksToTheResetPageUnderTheBaseUrl() throws Exception {
            assertThat(resetLink("3f1c-token")).isEqualTo("http://localhost:8080/reset-password?token=3f1c-token");
        }
    }

    @Nested
    @SpringBootTest(properties = "app.base-url=https://api.example.com/")
    @ExtendWith(OutputCaptureExtension.class)
    class BaseUrlWithTrailingSlash extends Base {

        @Test
        void noDoubleSlashAndTheTokenNeverReachesTheLogs(CapturedOutput output) throws Exception {
            assertThat(resetLink("secret-reset-token-42"))
                    .isEqualTo("https://api.example.com/reset-password?token=secret-reset-token-42");
            emailService.sendConfirmationEmail("dave@example.com", "secret-confirm-token-42");

            assertThat(output.getAll())
                    .doesNotContain("secret-reset-token-42")
                    .doesNotContain("secret-confirm-token-42");
        }
    }

    @Nested
    @SpringBootTest(properties = {
            "app.base-url=https://api.example.com",
            "spring-boot-starter-auth.email.reset-password-url=https://app.example.com/account/reset?lang=fr"})
    class ConfiguredUrl extends Base {

        @Test
        void linksToTheConfiguredPageWithTheTokenUrlEncoded() throws Exception {
            assertThat(resetLink("a+b/c=d&e f"))
                    .isEqualTo("https://app.example.com/account/reset?lang=fr&token=a%2Bb%2Fc%3Dd%26e%20f");
        }
    }

    private static String html(Part part) throws Exception {
        if (part.isMimeType("text/html")) {
            return (String) part.getContent();
        }
        if (part.getContent() instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart body = multipart.getBodyPart(i);
                String html = html(body);
                if (html != null) {
                    return html;
                }
            }
        }
        return null;
    }
}
