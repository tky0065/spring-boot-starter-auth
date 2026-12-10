# Issue #13 — Codes HTTP d'échec du login (401 / 403)

Issue : tky0065/spring-boot-starter-auth#13 (parent #1, spec `docs/specs/2026-12-10-version-2-0-0.md`). Branche `issue-13-codes-echec-login`, base `master` 970febc. Autonomie : autopilot.

## Spécification (issue = spec approuvée)

- Mauvais mot de passe → 401 sans token ; utilisateur inconnu → 401 avec le même corps.
- Compte inactif → 403 ; compte verrouillé → 403 ; sans token.
- Login réussi inchangé (200 + paire de tokens).
- L'échec est enregistré dans l'historique de connexion ; le verrouillage après échecs répétés fonctionne.

## Décisions

- Le mot de passe est vérifié **avant** l'état du compte : 403 n'est renvoyé que si le mot de passe est correct. Avec un mauvais mot de passe, un compte inactif ou verrouillé répond 401 comme un compte inconnu : pas d'énumération ni de révélation de l'état du compte. Un utilisateur inconnu passe aussi par l'`AuthenticationManager` (le `DaoAuthenticationProvider` masque l'inconnu en `BadCredentialsException` et égalise le temps de réponse).
- Toute `AuthenticationException` de l'`AuthenticationManager` (y compris `DisabledException`/`LockedException` d'un provider de l'hôte, vérifiées avant le mot de passe) → 401 uniforme.
- Le service lève `BadCredentialsException`, `DisabledException`, `LockedException` (Spring Security) ; le contrôleur les traduit en 401 / 403 / 403 avec des corps fixes. Toute autre erreur → 500 générique (« An error occurred during login »), sans message interne. Le `catch (Exception)` du service qui renvoyait 200 est supprimé. `AccessTokenIssuanceException` (#7) reste un 500 générique sans effet de bord.
- Historique : `recordLoginAttempt` construisait une `LoginHistory` sans jamais la sauvegarder ; elle est maintenant persistée (avec `failureReason` pour les échecs : `BAD_CREDENTIALS`, `ACCOUNT_DISABLED`, `ACCOUNT_LOCKED`).
- Compteur d'échecs / verrouillage : seuls les mauvais mots de passe sur un compte actif et non verrouillé comptent (un compte déjà verrouillé ne voit pas son verrouillage prolongé ni l'e-mail renvoyé). Les refus 403 sont enregistrés dans l'historique sans compter.
- Échec d'envoi de l'e-mail de verrouillage : journalisé, n'empêche ni le verrouillage ni le 401.

## Tâche unique (TDD)

1. Tests : `src/test/java/com/example/host/LoginFailureStatusTest` (mauvais mot de passe, inconnu même corps, inactif, verrouillé, inactif/verrouillé + mauvais mot de passe → 401, historique, verrouillage après 3 échecs, succès inchangé) ; mise à jour de `HostApplicationStartupTest.loginWithWrongPasswordIssuesNoToken` (401).
2. Implémentation : `AuthService.login` / `recordLoginAttempt` / `lockUser`, `AuthController.login`.
3. Validation : `export JAVA_HOME=~/.sdkman/candidates/java/25.0.5.0+8-tem; mvn clean verify`.
