# Issue #18 — Google avec les scopes par défaut (`openid`) : connexion OIDC

Spec : issue #18 (autopilot) + `docs/specs/2026-12-10-version-2-0-0.md`. Branche `issue-18-google-oidc`
(base `master` 35b7dd8).

## Constat

Scopes Google par défaut (`openid`, `profile`, `email`) : Spring passe par `OidcAuthorizationCodeAuthenticationProvider`
et `OidcUserService`, pas par `CustomOAuth2UserService`. Le principal est un `DefaultOidcUser` ;
`OAuth2AuthenticationSuccessHandler#resolveUser` lève `IllegalStateException`. Aucune règle du starter (e-mail
vérifié, compte désactivé/verrouillé, collision) n'est appliquée.

## Décisions

1. Règles extraites de `CustomOAuth2UserService` dans `OAuth2AccountResolver` (package-private) :
   attributs du fournisseur -> `AuthUser` (création, mise à jour, refus). Les deux services l'utilisent.
2. Nouveau `CustomOidcUserService extends OidcUserService` : `super.loadUser` (id token + userinfo), puis le
   résolveur sur `oidcUser.getClaims()` (`email_verified` lu dans les claims OIDC), retourne un
   `OidcUserPrincipal`.
3. `OidcUserPrincipal extends OAuth2UserPrincipal implements OidcUser` : le success handler, inchangé, le reconnaît.
4. Bean `@ConditionalOnMissingBean(CustomOidcUserService.class)` dans `AuthAutoConfiguration`, branché par
   `userInfoEndpoint(u -> u.userService(...).oidcUserService(...))` dans `SecurityConfig`.
5. Constructeur public de `CustomOAuth2UserService` inchangé.
6. Docs : retrait du contournement `scope=email,profile` (README OAuth2 + exemple complet + `complete.properties`),
   ligne OAuth2 dans la note de migration.

## Tâches (TDD)

1. `OAuth2OidcLoginTest` (registration Google par défaut, scopes incluant `openid`) : nouveau compte, compte
   existant, `email_verified=false` refusé, désactivé, verrouillé, levée du verrou échu, collision username,
   fournisseur différent, refresh token utilisable, autorisation demandant `openid`, chaîne branchée sur
   `CustomOidcUserService`. Rouge.
2. Extraction + service OIDC + principal + bean + câblage. Vert ; `OAuth2LoginTest` (GitHub, Google sans openid)
   inchangé et vert.
3. Docs + `ReadmeExamplesTest`. `mvn clean verify`.
