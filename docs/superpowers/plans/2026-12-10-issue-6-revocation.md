# Issue #6 — Révocation : logout de la lignée, reset de mot de passe, utilisateur désactivé : plan

> **For agentic workers:** superpowers:executing-plans (une tâche cohérente, exécution native).

**Goal:** `POST /api/auth/logout` révoque la lignée courante ; une réinitialisation de mot de passe révoque toutes les lignées de l'utilisateur ; le refresh d'un utilisateur désactivé ou verrouillé est refusé (ADR-0001).

**Spec:** `docs/specs/2026-12-10-version-2-0-0.md`, issue #6. Vocabulaire : `GLOSSARY.md`.

## Décisions (autopilot)

- Logout : corps JSON `{"refreshToken": "..."}` (même DTO `RefreshRequest` que le refresh), endpoint authentifié (401 sans access token, inchangé).
  - Corps absent ou `refreshToken` vide → 400 : un client qui oublie le corps ne doit pas croire sa lignée révoquée.
  - Refresh token inconnu, déjà révoqué, ou appartenant à un autre utilisateur → 200 sans effet (idempotent, ne révèle pas l'existence d'un token, un utilisateur ne peut pas révoquer la lignée d'un autre).
  - Refresh token déjà utilisé (ancien token d'une lignée encore vivante) mais à l'utilisateur courant → la lignée est révoquée : le token identifie bien la lignée et son propriétaire.
  - L'access token n'est pas mis en liste noire ; il expire seul.
- `IAuthService.logout()` devient `logout(String refreshToken)` (rupture assumée en 2.0.0).
- Reset de mot de passe : révocation de toutes les lignées de l'utilisateur **avant** l'enregistrement du nouveau mot de passe (si l'enregistrement échoue, l'utilisateur doit seulement se reconnecter ; l'inverse laisserait des sessions vivantes après changement de mot de passe).
- Utilisateur désactivé ou verrouillé : refresh → 401, contrôlé après les contrôles du token (inconnu → révoqué → réutilisation → expiré → utilisateur) et avant la rotation. Le refresh token n'est ni consommé ni révoqué : il redevient utilisable si le compte est réactivé avant son expiration. Un verrouillage dont la durée (24 h) est écoulée est levé comme au login (`unlockWhenTimeExpired`).
- `RefreshTokenService.rotate(String, Predicate<AuthUser>)` reçoit le contrôle d'utilisateur depuis `AuthService` ; `revokeLineageOf(String, Long)` et `revokeAllLineages(AuthUser)` ajoutés.

## Task 1

- [ ] Tests rouges `RevocationTest` (`com.example.host`) : deux lignées + logout, logout après rotation, logout avec token d'un autre utilisateur, token inconnu, corps absent, sans access token, access token toujours valide après logout, reset → toutes les lignées rejetées, utilisateur désactivé / verrouillé / verrouillage expiré. `ProtectedEndpointsTest#logoutWorksWithValidToken` envoie le refresh token.
- [ ] Implémentation : `RefreshTokenRepository`, `RefreshTokenService`, `IAuthService`/`AuthService`, `AuthController#logout`.
- [ ] `mvn clean verify` (JDK 25) vert ; commit `feat(auth): ... (refs #6)`.
