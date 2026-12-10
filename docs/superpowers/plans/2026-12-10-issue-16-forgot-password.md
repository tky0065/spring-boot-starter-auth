# Issue #16 — Forgot-password ne révèle plus l'existence des comptes

Issue : tky0065/spring-boot-starter-auth#16 (parent #1, spec `docs/specs/2026-12-10-version-2-0-0.md`). Branche `issue-16-forgot-password`, base `master` 0727227. Autonomie : autopilot.

## Spécification (issue = spec approuvée)

- `POST /api/auth/forgot-password` : même statut et même corps pour un e-mail connu ou inconnu.
- L'e-mail de réinitialisation n'est envoyé que si le compte existe.
- Test d'intégration ; README et guide de migration à jour ; `ReadmeExamplesTest` vert.

## Décisions

- Réponse unique : **200**, texte `If an account exists for this email, a password reset link has been sent`.
- Token + e-mail seulement pour un compte **local** (`provider` `LOCAL` ou nul) **actif** (`enabled`). Compte OAuth2 (pas de mot de passe local ; lui en créer un ouvrirait un second moyen de connexion) ou compte désactivé (interrupteur administrateur, le login le refuserait) : rien, journalisé en DEBUG. Compte verrouillé ou e-mail non confirmé : l'e-mail part (moyen de récupération légitime).
- Échec d'envoi : attrapé dans `AuthService.initiatePasswordReset`, journalisé en ERROR, même réponse 200. Le token enregistré reste (inoffensif, expire en 24 h).
- Hors périmètre, signalé : écart de temps de réponse (l'envoi SMTP est synchrone) ; `confirm-email` et `reset-password` reposent sur un token, ils ne révèlent rien sur les comptes ; il n'existe pas d'endpoint de renvoi de confirmation.

## Tâche unique (TDD)

1. Test `src/test/java/com/example/host/ForgotPasswordTest.java` (`@MockitoSpyBean IEmailService`) : connu vs inconnu → même statut/corps ; e-mail envoyé seulement au compte connu ; OAuth2 et désactivé → rien ; échec d'envoi → même réponse.
2. Implémentation : `AuthService.initiatePasswordReset`, `AuthController.forgotPassword`, Javadoc `IAuthService`.
3. Docs : ligne forgot-password du README (tableau + section e-mails), ligne dans `docs/migration-1.x-vers-2.0.md`.
4. Validation : `export JAVA_HOME=~/.sdkman/candidates/java/25.0.5.0+8-tem; mvn clean verify`.
