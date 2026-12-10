# Issue #8 — OAuth2 émet la même paire access token + refresh token

Spec : issue #8 (autopilot, `ready-for-agent`) + `docs/specs/2026-12-10-version-2-0-0.md` + ADR-0001.
Branche : `issue-8-oauth2-paire` (base `master` f7f5e39).

## Constat (code lu)

- `OAuth2AuthenticationSuccessHandler` caste `(AuthUser) authentication` : `ClassCastException` à chaque succès
  (l'`Authentication` est un `OAuth2AuthenticationToken` dont le principal est un `OAuth2UserPrincipal`).
- Le handler n'émet qu'un access token ; aucune lignée n'est ouverte.
- `redirect_uri` est accepté sans contrôle si `authorized-redirect-uris` est vide, et le contrôle par
  `startsWith` laisse passer `http://localhost:3000.evil.com`. Inacceptable dès qu'un refresh token (7 j) part
  dans l'URL.
- `oauth2.enabled=true` sans `spring.security.oauth2.client.registration.*` : échec de démarrage peu lisible
  (pas de `ClientRegistrationRepository`).
- `GithubOAuth2UserInfo.getId()` caste en `Integer` (un id désérialisé en `Long` casse).

- Trouvé en TDD : `AuthUser.prePersist` forçait `provider = LOCAL` ; tout compte OAuth2 était ensuite refusé
  (« déjà inscrit avec LOCAL ») à sa deuxième connexion. Et `registerNewUser` ne posait pas de `username` :
  access token sans sujet, inutilisable par le filtre JWT.

## Décisions

1. Livraison inchangée : redirection vers `success-url` (ou `redirect_uri` autorisé) avec les tokens en paramètres
   de requête ; ajout de `refreshToken`, `expiresIn`, `refreshExpiresIn` (mêmes noms que `AuthResponse`).
   Le fragment (`#`) serait plus sûr mais casse le contrat client 1.x ; hors périmètre (« pas de nouvelle
   fonctionnalité »), le cookie HttpOnly est explicitement hors périmètre de la spec.
2. Utilisateur résolu depuis le principal `OAuth2UserPrincipal#getUser()` ; sinon `IllegalStateException`.
3. Paire émise par `JwtService.generateToken` + `RefreshTokenService.open` (comme le login), sans toucher
   `AuthService`/`JwtService`.
4. `redirect_uri` : honoré seulement s'il correspond à une entrée de `authorized-redirect-uris` (même schéma,
   hôte, port ; chemin préfixe). Liste vide : `redirect_uri` refusé (on ne redirige que vers `success-url`).
5. Nouveau compte OAuth2 : `username` = e-mail ; comptes 1.x sans `username` complétés à la connexion suivante.
   `prePersist` ne met `LOCAL` que si le fournisseur est absent.
6. `oauth2.enabled=true` sans `ClientRegistrationRepository` : `IllegalStateException` explicite au démarrage
   nommant les propriétés à définir.

## Tâches (TDD)

1. Test `OAuth2LoginTest` (contexte avec enregistrements google/github factices, `oauth2.enabled=true`) :
   handler appelé avec un `OAuth2AuthenticationToken` simulé → redirection avec `token`, `refreshToken`,
   durées ; `POST /api/auth/refresh` répond 200 ; une lignée en base. Redirections non autorisées refusées.
   `GET /oauth2/authorize/google` redirige vers Google avec callback `/oauth2/callback/google`.
2. Test de démarrage : `oauth2.enabled=true` sans enregistrement → message clair ; défaut → démarre.
3. Implémentation : handler, bean factory (ajout `RefreshTokenService`), garde dans `SecurityConfig`, id GitHub.
4. Vérification : `mvn clean verify` (JDK 25).

## Preuves

`mvn clean verify` (JDK 25) : 60 tests, 0 échec (47 avant + 13 : `OAuth2LoginTest` 10, `OAuth2StartupTest` 3).
