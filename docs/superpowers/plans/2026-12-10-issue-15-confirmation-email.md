# Issue #15 — Confirmation d'e-mail exigée au login

Issue : tky0065/spring-boot-starter-auth#15 (parent #1, spec `docs/specs/2026-12-10-version-2-0-0.md`). Branche `issue-15-confirmation-email`, base `master` 35b7dd8. Autonomie : autopilot (issue = spec approuvée).

## Spécification (décision utilisateur du 2026-12-10)

- Propriété `spring-boot-starter-auth.registration.require-email-verification`, défaut `true`.
- `true` : un compte local dont l'e-mail n'est pas confirmé ne se connecte pas — 403 seulement si le mot de passe est correct (mauvais mot de passe → 401, comme #13) ; refresh refusé (401, comme `mayRefresh` de #6). Après `GET /api/auth/confirm-email?token=…`, le login fonctionne.
- `false` : compte utilisable dès l'inscription (comportement 1.x).
- Comptes OAuth2 non concernés.
- `AuthUser.prePersist` n'écrase plus `enabled` décidé par le service.

## Décisions

- **`emailVerified` porte la règle ; `enabled` reste l'interrupteur administrateur** (vrai à l'inscription, défaut du champ `true`). `confirmEmail` met `emailVerified=true` et efface le token, sans toucher `enabled` (une confirmation ne réactive pas un compte désactivé).
- **La règle ne s'applique qu'aux comptes `LOCAL`** (ou sans fournisseur, comptes 1.x) : un compte GitHub (`emailVerified=false`, GitHub ne l'atteste pas) n'est pas bloqué ; Google est déjà refusé si l'e-mail n'est pas vérifié (#8).
- `prePersist` ne force plus ni `enabled` ni `emailVerified` : le service (inscription locale : `enabled=true`, `emailVerified=false` ; OAuth2 : attestation du fournisseur) ou l'hôte décide. `accountNonLocked`/`failedAttempts` restent initialisés.
- Login : ordre des contrôles après mot de passe correct : désactivé (`ACCOUNT_DISABLED`) → verrouillé (`ACCOUNT_LOCKED`) → e-mail non confirmé (`EMAIL_NOT_VERIFIED`, nouvelle `EmailNotVerifiedException extends AccountStatusException`) → 403 `Email not verified. Please check your email.`. Enregistré dans l'historique, ne compte pas pour le verrouillage.
- **Inscription** : avec la règle active, la réponse de `POST /api/auth/register` ne contient plus d'access token (sinon le compte non confirmé obtiendrait un accès de 15 min) ; avec `false`, inchangée.
- Confirmation : `GET` (lien de l'e-mail), token sans expiration (inchangé, hors périmètre).

## Tâche unique (TDD)

1. Tests : `src/test/java/com/example/host/EmailVerificationTest` (règle active : inscription sans token → login 403 + historique `EMAIL_NOT_VERIFIED` sans compter ; mauvais mot de passe → 401 ; confirmation → login 200 ; refresh refusé si l'e-mail n'est plus confirmé ; compte désactivé reste désactivé après confirmation ; compte GitHub non confirmé non bloqué au refresh ; `false` : inscription → login 200 avec token).
2. Implémentation : `AuthProperties.Registration`, `AuthUser`, `AuthService`, `AuthController`, `EmailNotVerifiedException`, bean `authService` de `AuthAutoConfiguration`.
3. Docs : README (propriété, inscription, login, endpoints), `docs/migration-1.x-vers-2.0.md`, `GLOSSARY.md`.
4. Validation : `export JAVA_HOME=~/.sdkman/candidates/java/25.0.5.0+8-tem; mvn clean verify`.
