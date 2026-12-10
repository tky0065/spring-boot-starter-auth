# Issue #7 — Point d'extension JwtClaimsCustomizer

Issue : tky0065/spring-boot-starter-auth#7 (parent #1, spec `docs/specs/2026-12-10-version-2-0-0.md`). Branche `issue-7-claims-customizer`, base `master` f7f5e39. Autonomie : autopilot.

## Spécification (issue = spec approuvée)

- Interface publique `api.JwtClaimsCustomizer` : `void customize(AuthUser user, Map<String, Object> claims)`.
- Tous les beans `JwtClaimsCustomizer` de l'hôte sont appliqués, dans l'ordre `@Order`, à chaque émission d'access token. Toutes les émissions passent par `JwtService.generateToken` (login et refresh via `AuthService`, OAuth2 via `OAuth2AuthenticationSuccessHandler`).
- Claims réservés : `sub`, `iat`, `exp`, `roles`. Les modifier ou les retirer produit une erreur explicite.
- Sans customizer, l'access token est inchangé (`sub`, `iss`, `iat`, `exp`, `roles`).

## Décisions

- Le customizer reçoit une map mutable déjà remplie de tous les claims standard (dont les réservés), pour pouvoir les lire.
- Erreur explicite = `IllegalStateException` levée à l'émission, juste après le customizer fautif, nommant sa classe, le claim et la liste des réservés. Détection par comparaison avec un instantané (copies défensives des valeurs) : écrasement, mutation en place ou suppression sont tous détectés. Réécrire la même valeur n'est pas une erreur.
- `iss` reste hors de la liste réservée (liste exacte de la spec) : un hôte peut légitimement imposer son propre émetteur ; rien dans le starter ne valide `iss`.
- Injection : `ObjectProvider<JwtClaimsCustomizer>.orderedStream()` dans le bean `jwtService` (toujours `@ConditionalOnMissingBean`). Le constructeur `JwtService(AuthProperties)` est conservé (aucun customizer).

## Tâche unique (TDD)

1. Tests :
   - `src/test/java/com/example/claims/` : `ClaimsApplication` (application hôte dédiée, deux customizers `@Order(2)` déclaré avant `@Order(1)`), `JwtClaimsCustomizerTest` (login et refresh : claim ajouté présent ; ordre `@Order` visible dans le token).
   - `src/test/java/com/example/host/JwtServiceClaimsTest` (unitaire) : sans customizer, exactement `sub, iss, iat, exp, roles` ; écrasement/suppression d'un claim réservé → `IllegalStateException` explicite.
2. Implémentation : `api/JwtClaimsCustomizer`, `JwtService`, bean `jwtService` d'`AuthAutoConfiguration`.
3. Validation : `export JAVA_HOME=~/.sdkman/candidates/java/25.0.5.0+8-tem; mvn clean verify` (47 existants + nouveaux, verts).
