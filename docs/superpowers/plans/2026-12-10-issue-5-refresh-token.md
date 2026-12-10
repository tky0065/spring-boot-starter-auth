# Issue #5 — Refresh token : paire au login, rotation, réutilisation : plan

> **For agentic workers:** superpowers:executing-plans (une tâche cohérente, exécution native).

**Goal:** le login renvoie access token + refresh token + durées ; `POST /api/auth/refresh` fait la rotation ; la réutilisation révoque la lignée (ADR-0001).

**Spec:** `docs/specs/2026-12-10-version-2-0-0.md`, issue #5. Vocabulaire : `GLOSSARY.md`.

## Décisions (autopilot)

- Propriétés `jwt.access-token-ttl` (`Duration`, 15m) et `jwt.refresh-token-ttl` (`Duration`, 7d) ; `jwt.expiration` supprimée.
- Valeur : 32 octets `SecureRandom`, base64url sans padding ; stockage : SHA-256 hex (`token_hash`, unique). Jamais la valeur.
- Entité `RefreshToken` (`refresh_tokens`) : hash, utilisateur (FK `ON DELETE CASCADE`), `lineage_id` (UUID), `expires_at`, `used_at`, `revoked_at`, `created_at`.
- Expiration glissante : chaque refresh token issu d'une rotation vit `refresh-token-ttl` à partir de son émission.
- Rotation : marquage « utilisé » par `UPDATE ... WHERE used_at IS NULL AND revoked_at IS NULL` (atomique) ; 0 ligne → traité comme réutilisation (course concurrente). Les entrées expirées de la lignée sont supprimées.
- Révocation : `revoked_at` posé sur la lignée, puis suppression de ses entrées utilisées ou expirées ; le dernier refresh token reste comme marqueur révoqué jusqu'à son expiration (purge globale = application hôte).
- Ordre des contrôles : inconnu → révoqué → utilisé (réutilisation) → expiré ; tous → 401 `ErrorResponse`.
- `RefreshTokenService` : `@Transactional(noRollbackFor = InvalidRefreshTokenException.class)` pour que la révocation soit validée malgré le 401. `Clock` injectable (constructeur).
- `IAuthService.refresh(String)` ajouté ; `AuthService` reçoit `RefreshTokenService`. Inscription, OAuth2 (#8), logout (#6), profil/historique (#12) inchangés.

## Task 1

- [ ] Tests rouges (`com.example.host`) : `RefreshTokenFlowTest` (paire au login, rotation, ancien rejeté, réutilisation → lignée révoquée, deux lignées indépendantes, inconnu 401, base sans valeur en clair, access token = `access-token-ttl`), `RefreshTokenExpiryTest` (TTL court → 401), `HostApplicationStartupTest` passe à 15 min.
- [ ] Implémentation : `AuthProperties`, `JwtService`, `AuthResponse`, `RefreshRequest`, `RefreshToken`, `RefreshTokenRepository`, `RefreshTokenService`, `InvalidRefreshTokenException`, `IAuthService`/`AuthService`, `AuthController#refresh`, `AuthAutoConfiguration`.
- [ ] `mvn clean verify` (JDK 25) vert ; commit `feat(auth): refresh token rotation with lineage revocation (refs #5)`.
