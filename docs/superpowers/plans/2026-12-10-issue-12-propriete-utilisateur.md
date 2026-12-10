# Issue #12 — Propriété de l'utilisateur sur profil et historique de connexion

Issue : tky0065/spring-boot-starter-auth#12 (parent #1, spec `docs/specs/2026-12-10-version-2-0-0.md`). Branche `issue-12-propriete-utilisateur`, base `master` 990f5ab. Autonomie : autopilot.

## Spécification (issue = spec approuvée)

- `PUT /api/auth/{userId}/profile` et `GET /api/auth/{userId}/login-history` : un utilisateur authentifié n'agit que sur son propre `{userId}` ; sinon **403** (`ErrorResponse`), sans appeler le service. Routes inchangées.
- Pour lui-même : comportement inchangé (200).
- Sans access token : 401 (inchangé depuis #3).

## Décision

Vérification explicite dans `AuthController` : l'identifiant de l'utilisateur courant vient de `IAuthService.getCurrentUser().getId()` (résolu depuis le nom du principal). Comparé à `{userId}` ; différent → 403. Un `{userId}` inexistant donne aussi 403 (pas d'énumération).
Les `@PreAuthorize("@userSecurity.hasUserId(#userId)")` inertes sont supprimés. Pas de sécurité par méthode activée (elle s'imposerait au code de l'application hôte). Pas de rôle admin de contournement (aucun n'existe). Aucun fichier login/JWT touché (#5 en parallèle).

## Tâche unique (TDD)

1. Test d'intégration `src/test/java/com/example/host/UserOwnershipTest.java` (HostApplication, MockMvc) : deux utilisateurs alice/bob, tokens via `POST /api/auth/login`.
   - alice → PUT profil de bob : 403, profil de bob inchangé ; GET historique de bob : 403.
   - alice → PUT son profil : 200 + prénom mis à jour ; GET son historique : 200.
   Rouge attendu sur les cas 403.
2. Implémentation dans `AuthController` ; retirer `@PreAuthorize` et son import.
3. Validation : `export JAVA_HOME=~/.sdkman/candidates/java/25.0.5.0+8-tem; mvn clean verify` (34 tests existants + nouveaux, verts).
