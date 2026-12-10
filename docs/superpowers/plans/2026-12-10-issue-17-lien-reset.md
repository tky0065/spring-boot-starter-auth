# Issue #17 — Lien de réinitialisation du mot de passe utilisable

Issue : https://github.com/tky0065/spring-boot-starter-auth/issues/17 (autopilot : issue = spec approuvée).
Branche : `issue-17-lien-reset`, base `master` 0727227.

## Décisions

- Nouvelle propriété typée `spring-boot-starter-auth.email.reset-password-url` (groupe `email` d'`AuthProperties`),
  cohérente avec les URL frontend du starter (`spring-boot-starter-auth.oauth2.success-url`). Typée plutôt qu'`@Value` :
  `ReadmeExamplesTest` ne lit pas les défauts `@Value` imbriqués (`${a:${b}}`).
- Défaut (propriété absente ou vide) : `{app.base-url}/reset-password`.
- Lien = URL configurée + paramètre `token` encodé strictement (`UriComponentsBuilder`, variable d'URI, gère une URL
  qui a déjà une chaîne de requête). Variable de modèle `resetUrl` inchangée. L'API reste `POST`.
- Lien de confirmation (`GET /api/auth/confirm-email`) inchangé : il fonctionne.

## Tâche unique (TDD)

1. Test `com.example.host.PasswordResetEmailTest` (rouge) : `JavaMailSender` de test qui capture les `MimeMessage` ;
   défaut → `http://localhost:8080/reset-password?token=…` ; URL configurée (avec `?lang=fr`) + token à encoder
   (`a+b/c=d&e`) ; aucun lien vers `/api/auth/reset-password`.
2. `AuthProperties.Email.resetPasswordUrl` ; `EmailService.sendPasswordResetEmail` construit le lien (vert).
3. README (ligne du tableau des propriétés, section « Comptes et e-mails » point réinitialisation) et
   `docs/migration-1.x-vers-2.0.md`.
4. `mvn clean verify` vert ; commit ; push de la branche seule.
