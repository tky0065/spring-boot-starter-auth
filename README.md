# Spring Boot Starter Auth

Starter Spring Boot qui fournit à une application hôte l'authentification de ses utilisateurs : inscription, login, access token JWT et refresh token à rotation, connexion OAuth2 (Google, GitHub), confirmation d'e-mail, mot de passe oublié, verrouillage après échecs, historique de connexion et documentation Swagger UI.

**Version 2.0.0** : Spring Boot 4.2, refresh tokens, endpoints protégés par défaut, beans remplaçables. Vous venez de la 1.x ? Lisez la [note de migration 1.x → 2.0](docs/migration-1.x-vers-2.0.md).

## Sommaire

- [Prérequis et installation](#prérequis-et-installation)
- [Démarrage rapide](#démarrage-rapide)
- [Référence des propriétés](#référence-des-propriétés)
- [Endpoints](#endpoints)
- [Chemins publics](#chemins-publics)
- [Inscription libre](#inscription-libre)
- [Access token et refresh token](#access-token-et-refresh-token)
- [Échecs du login](#échecs-du-login)
- [Données de l'utilisateur](#données-de-lutilisateur)
- [Comptes et e-mails](#comptes-et-e-mails)
- [Remplacer un bean](#remplacer-un-bean)
- [Ajouter des claims : `JwtClaimsCustomizer`](#ajouter-des-claims--jwtclaimscustomizer)
- [OAuth2](#oauth2)
- [CORS](#cors)
- [Swagger UI](#swagger-ui)
- [Schéma de base de données et purge](#schéma-de-base-de-données-et-purge)
- [Exemple de configuration complète](#exemple-de-configuration-complète)

## Prérequis et installation

- Spring Boot **4.2.x** (application servlet, Spring MVC).
- Java **17** ou plus (bytecode Java 17, testé avec Java 25).
- Une base de données relationnelle et son pilote JDBC, fournis par l'application hôte.

Maven :

```xml
<dependency>
    <groupId>io.github.tky0065</groupId>
    <artifactId>spring-boot-starter-auth</artifactId>
    <version>2.0.0</version>
</dependency>
```

Gradle :

```groovy
implementation 'io.github.tky0065:spring-boot-starter-auth:2.0.0'
```

Le starter apporte Spring MVC, Spring Security, OAuth2 Client, Spring Data JPA, Bean Validation, Spring Mail, Thymeleaf (modèles d'e-mail), springdoc-openapi 3.2.1 et JJWT 0.13 (sérialisation Gson ; aucune dépendance à Jackson 2).

Le starter n'est pas une application : il ne contient ni classe principale, ni `application.properties`, ni migrations. Il se charge par auto-configuration (`AuthAutoConfiguration`, déclarée dans `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`), sans scan de composants. Ses entités et dépôts JPA sont ajoutés à ceux de votre application ; si vous déclarez vous-même `@EntityScan` ou `@EnableJpaRepositories`, ajoutez-y `com.enokdev.spring_boot_starter_auth.entities` et `com.enokdev.spring_boot_starter_auth.repositories`.

## Démarrage rapide

Une application hôte démarre avec une datasource et le secret de signature :

<!-- readme-example:minimal -->
```properties
# Base de données de l'application hôte (ici PostgreSQL ; pilote JDBC à ajouter à vos dépendances)
spring.datasource.url=jdbc:postgresql://localhost:5432/app
spring.datasource.username=app
spring.datasource.password=${DB_PASSWORD}
# Le starter n'embarque pas de migrations : laissez JPA créer ses tables, ou utilisez le DDL de la note de migration
spring.jpa.hibernate.ddl-auto=update

# Seule propriété obligatoire du starter : au moins 32 octets (256 bits) en UTF-8
spring-boot-starter-auth.jwt.secret=${JWT_SECRET}
```

Sans `spring-boot-starter-auth.jwt.secret`, ou avec un secret de moins de 32 octets, le démarrage échoue avec un message qui nomme la propriété. Générez-en un, par exemple avec `openssl rand -base64 48`. La valeur est lue telle quelle comme une chaîne UTF-8 (elle n'est pas décodée en Base64).

Ensuite :

```bash
# connexion (compte inscrit dont l'e-mail est confirmé) : renvoie l'access token et le refresh token
curl -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username": "alice", "password": "Correct-password1"}'

# appel d'un endpoint protégé
curl http://localhost:8080/api/auth/current-user -H "Authorization: Bearer $ACCESS_TOKEN"
```

## Référence des propriétés

### Propriétés du starter

| Propriété | Défaut | Description |
|---|---|---|
| `spring-boot-starter-auth.jwt.secret` | aucun (**obligatoire**) | Clé HMAC de signature des access tokens, lue en UTF-8, au moins 32 octets (256 bits). |
| `spring-boot-starter-auth.jwt.access-token-ttl` | `15m` | Durée de validité d'un access token (`Duration` : `900s`, `15m`, `1h`…). |
| `spring-boot-starter-auth.jwt.refresh-token-ttl` | `7d` | Durée de validité d'un refresh token, comptée depuis son émission (login ou rotation). |
| `spring-boot-starter-auth.security.public-paths` | vide | Motifs de chemins ajoutés aux [chemins publics](#chemins-publics) du starter (ex. `/api/public/**`). |
| `spring-boot-starter-auth.registration.enabled` | `true` | Active l'[inscription libre](#inscription-libre). |
| `spring-boot-starter-auth.registration.require-email-verification` | `true` | Exige la [confirmation de l'e-mail](#confirmation-de-le-mail) avant le login et le refresh d'un compte local. |
| `spring-boot-starter-auth.oauth2.enabled` | `false` | Active la [connexion OAuth2](#oauth2). |
| `spring-boot-starter-auth.oauth2.success-url` | `/` | URL vers laquelle le navigateur est redirigé, avec les tokens, après une connexion OAuth2 réussie. |
| `spring-boot-starter-auth.oauth2.failure-url` | `/login?error=true` | URL de redirection après un échec OAuth2 (un paramètre `error` y est ajouté). |
| `spring-boot-starter-auth.oauth2.authorized-redirect-uris` | vide | URL absolues `http(s)` acceptées pour un paramètre `redirect_uri` ; vide : tout `redirect_uri` est refusé. |
| `spring-boot-starter-auth.cors.allowed-origins` | aucun | Origines autorisées sur `/api/auth/**`, motifs acceptés (`https://*.example.com`). Absente : aucun filtre CORS du starter, aucune origine autorisée. `*` exige `allow-credentials=false`. |
| `spring-boot-starter-auth.cors.allowed-methods` | `GET,POST,PUT,DELETE,PATCH,OPTIONS` | Méthodes autorisées. |
| `spring-boot-starter-auth.cors.allowed-headers` | `Authorization,Content-Type,X-Requested-With,Accept,Origin,Access-Control-Request-Method,Access-Control-Request-Headers` | En-têtes autorisés. |
| `spring-boot-starter-auth.cors.exposed-headers` | `Authorization` | En-têtes exposés au navigateur. |
| `spring-boot-starter-auth.cors.allow-credentials` | `true` | Autorise les requêtes avec identifiants (cookies, en-tête `Authorization`). |
| `spring-boot-starter-auth.cors.max-age` | `3600` | Durée de cache des requêtes préalables (secondes). |
| `spring-boot-starter-auth.swagger.title` | `Authentication API` | Titre de la documentation OpenAPI. |
| `spring-boot-starter-auth.swagger.description` | `API for authentication management` | Description de la documentation OpenAPI. |
| `spring-boot-starter-auth.swagger.version` | `1.0` | Version affichée dans la documentation OpenAPI. |
| `spring-boot-starter-auth.email.reset-password-url` | aucun : `{app.base-url}/reset-password` | Page de votre application cliente vers laquelle pointe le lien de l'e-mail de réinitialisation du mot de passe ; `?token=…` (encodé) y est ajouté. Voir [Comptes et e-mails](#comptes-et-e-mails). |
| `app.email.from` | `no-reply@localhost` | Expéditeur des e-mails. |
| `app.base-url` | `http://localhost:8080` | Base des liens envoyés par e-mail : confirmation (`/api/auth/confirm-email`) et, par défaut, réinitialisation (`/reset-password`). |
| `app.support.email` | `support@localhost` | Adresse de support citée dans l'e-mail de verrouillage. |

`spring-boot-starter-auth.jwt.expiration` n'existe plus (remplacée par `access-token-ttl` et `refresh-token-ttl`) ; une valeur restante est ignorée.

### Propriétés Spring Boot utilisées

| Propriété | Rôle |
|---|---|
| `spring.datasource.*`, `spring.jpa.*` | Base de données de l'application hôte, où vivent les tables du starter. |
| `spring.mail.host`, `spring.mail.*` | Serveur SMTP. Facultatif : sans `spring.mail.host`, les e-mails sont journalisés (WARN) et non envoyés. |
| `spring.security.oauth2.client.registration.google.*`, `…github.*` | Fournisseurs OAuth2 (voir [OAuth2](#oauth2)). |

### Valeurs fixes

Ces valeurs ne sont pas configurables en 2.0 :

- verrouillage du compte après **3** mauvais mots de passe consécutifs, levé automatiquement après **24 h** (`app.security.*` de l'ancien README n'a jamais été lu) ;
- validité du lien de réinitialisation du mot de passe : **24 h** ;
- claim `iss` des access tokens : `DCB` (modifiable par un [`JwtClaimsCustomizer`](#ajouter-des-claims--jwtclaimscustomizer)) ;
- refresh token : 32 octets aléatoires encodés en base64url ; seul leur hash SHA-256 est stocké.

## Endpoints

| Méthode et chemin | Accès | Entrée | Réponses |
|---|---|---|---|
| `POST /api/auth/register` | public si l'inscription est activée | JSON `username`, `email`, `password` (6 caractères min.), `firstName`, `lastName` | 200 : `type`, `username`, `roles`, `email`, `firstName`, `lastName`, plus `token` (access token seul) si la [confirmation de l'e-mail](#confirmation-de-le-mail) n'est pas exigée, sinon `token` vaut `null` ; 400 : corps invalide, e-mail déjà inscrit (`Email already registered`) ou identifiant déjà pris (`Username already taken`), y compris un doublon arrivé en concurrence (`Email or username already registered`) ; 500 générique (`An error occurred during registration`) pour toute autre erreur, sans compte créé ; 403 : inscription désactivée |
| `POST /api/auth/login` | public | JSON `username`, `password` | 200 : paire de tokens ; 401, 403, 500 : voir [Échecs du login](#échecs-du-login) ; 400 : corps invalide |
| `POST /api/auth/refresh` | public | JSON `refreshToken` | 200 : nouvelle paire ; 401 : refresh token refusé |
| `POST /api/auth/logout` | access token | JSON `refreshToken` | 200 ; 400 : corps absent ; 401 : sans access token |
| `GET /api/auth/current-user` | access token | — | 200 : `id`, `username`, `email`, `roles`, `firstName`, `lastName`, `enabled`, `accountNonLocked`, `lastLogin` |
| `GET /api/auth/confirm-email?token=…` | public | paramètre `token` | 200 (texte), e-mail confirmé ; 400 : token inconnu ou déjà utilisé |
| `POST /api/auth/forgot-password?email=…` | public | paramètre `email` | toujours 200, même texte, que le compte existe ou non ; e-mail envoyé seulement à un compte local actif |
| `POST /api/auth/reset-password?token=…&newPassword=…` | public | paramètres `token`, `newPassword` | 200 (texte), toutes les sessions révoquées ; 400 : token inconnu ou expiré |
| `PUT /api/auth/{userId}/profile` | access token, propriétaire | JSON `firstName`, `lastName` (les autres champs sont ignorés) | 200 : `id`, `email`, `firstName`, `lastName`, `enabled`, `createdAt`, `lastLogin` ; 403 |
| `GET /api/auth/{userId}/login-history` | access token, propriétaire | — | 200 : liste de `timestamp`, `success`, `ipAddress`, `userAgent`, `location` (plus récent d'abord) ; 403 |
| `GET /oauth2/authorize/{google\|github}` | public, si OAuth2 activé | — | redirection vers le fournisseur |
| `GET /oauth2/callback/{google\|github}` | public, si OAuth2 activé | — | redirection vers `success-url` ou `failure-url` |

Les erreurs renvoyées par le starter ont la forme `{"message": "…", "timestamp": "…", "errorCode": null}`.

## Chemins publics

Les chemins publics sont accessibles sans access token. Par défaut :

- `/api/auth/login`, `/api/auth/register` (seulement si l'inscription est activée), `/api/auth/refresh`, `/api/auth/confirm-email`, `/api/auth/forgot-password`, `/api/auth/reset-password` ;
- `/oauth2/**` ;
- `/v3/api-docs`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` ;
- `/error` (pour qu'une erreur 400 ou 404 d'un endpoint public ne se transforme pas en 401).

Tout le reste, y compris les endpoints de votre application, exige un access token valide (`Authorization: Bearer …`) ; sinon la réponse est **401** sans corps. Ajoutez vos propres chemins publics :

```properties
spring-boot-starter-auth.security.public-paths=/api/public/**,/actuator/health
```

La liste effective est aussi disponible en Java : `SecurityConfig.publicPaths(authProperties)`.

## Inscription libre

`POST /api/auth/register` est actif par défaut. Avec `spring-boot-starter-auth.registration.enabled=false`, le contrôleur d'inscription n'est pas créé, la route n'est plus publique et répond **403** à tous, même si vous l'ajoutez à `security.public-paths`.

Cette propriété ne concerne que l'inscription libre : si OAuth2 est activé, la première connexion via Google ou GitHub crée toujours le compte.

### Confirmation de l'e-mail

Par défaut (`spring-boot-starter-auth.registration.require-email-verification=true`), un compte local doit confirmer son e-mail avant de se connecter :

1. `POST /api/auth/register` crée le compte (actif, e-mail non confirmé) et envoie le lien `{app.base-url}/api/auth/confirm-email?token=…`. La réponse ne contient **pas** d'access token.
2. Tant que l'e-mail n'est pas confirmé, le login répond **403** `Email not verified. Please check your email.` (seulement avec le bon mot de passe, sinon 401), et le refresh **401**.
3. `GET /api/auth/confirm-email?token=…` confirme l'e-mail (le token ne sert qu'une fois et n'expire pas) ; le login fonctionne ensuite.

Avec `require-email-verification=false`, un compte est utilisable dès son inscription et l'inscription renvoie un access token (comportement 1.x). La règle ne concerne que les comptes locaux : les comptes OAuth2 (Google, GitHub) n'ont pas de confirmation à faire.

Le champ `enabled` d'un utilisateur reste distinct : c'est l'interrupteur de votre administration (vrai à l'inscription). Confirmer l'e-mail ne réactive pas un compte désactivé.

## Access token et refresh token

Le login renvoie une paire :

```json
{
  "id": 1,
  "token": "eyJhbGciOiJIUzI1NiJ9…",
  "refreshToken": "q3VxQ0n9…",
  "expiresIn": 900,
  "refreshExpiresIn": 604800,
  "type": "Bearer",
  "username": "alice",
  "roles": ["ROLE_USER"]
}
```

- `token` : l'**access token**, un JWT signé en HMAC-SHA (HS256, HS384 ou HS512 selon la longueur du secret) valable `access-token-ttl`. Claims : `sub` (username), `iss`, `iat`, `exp`, `roles`, plus ceux de vos [`JwtClaimsCustomizer`](#ajouter-des-claims--jwtclaimscustomizer). À envoyer dans `Authorization: Bearer …`.
- `refreshToken` : le **refresh token**, une valeur opaque à usage unique valable `refresh-token-ttl`. Seul son hash est stocké en base.
- `expiresIn`, `refreshExpiresIn` : durées de validité en secondes.
- La réponse contient aussi les champs `email`, `firstName`, `lastName` et `message`, `null` au login.

Règles (ADR-0001) :

- **Lignée** : chaque login (ou connexion OAuth2) ouvre une lignée, c'est-à-dire une session sur un appareil. Deux logins donnent deux lignées indépendantes.
- **Rotation** : `POST /api/auth/refresh` avec `{"refreshToken": "…"}` renvoie une nouvelle paire et rend l'ancien refresh token inutilisable. Le nouveau refresh token vaut de nouveau `refresh-token-ttl` : une lignée utilisée régulièrement n'a pas de durée de vie maximale.
- **Réutilisation** : présenter un refresh token déjà utilisé répond 401 et **révoque toute la lignée** ; le dernier refresh token de la lignée est alors refusé lui aussi. Deux refresh simultanés du même token comptent comme une réutilisation : remplacez toujours le refresh token stocké par celui de la réponse et sérialisez les refresh côté client.
- **Refus** (401) : refresh token inconnu, expiré, révoqué ou réutilisé, ou utilisateur désactivé, verrouillé ou (compte local) dont l'e-mail n'est pas confirmé alors que la confirmation est exigée. Dans ce dernier cas, le refresh token n'est ni consommé ni révoqué : la session reprend si le compte est réactivé avant son expiration.
- **Logout** : `POST /api/auth/logout` avec l'access token et `{"refreshToken": "…"}` révoque la lignée de ce refresh token. Les autres lignées de l'utilisateur restent valides. Un refresh token inconnu ou appartenant à un autre utilisateur ne révoque rien (200).
- **Réinitialisation du mot de passe** : révoque toutes les lignées de l'utilisateur.
- **Access token** : il n'est jamais révoqué (pas de liste noire). Après un logout, une révocation ou la désactivation du compte, un access token déjà émis reste accepté jusqu'à son expiration (15 min par défaut).

## Échecs du login

| Situation | Code | Corps (`message`) |
|---|---|---|
| Mauvais mot de passe ou utilisateur inconnu | **401** | `Invalid username or password` (identique dans les deux cas) |
| Compte inactif, mot de passe correct | **403** | `Account is not activated. Please check your email.` |
| Compte verrouillé, mot de passe correct | **403** | `Account is locked. Please contact support.` |
| E-mail non confirmé (compte local, [confirmation exigée](#confirmation-de-le-mail)), mot de passe correct | **403** | `Email not verified. Please check your email.` |
| Erreur inattendue (dont l'échec d'un `JwtClaimsCustomizer`) | **500** | message générique |

Un compte inactif, verrouillé ou non confirmé n'est signalé qu'avec le bon mot de passe : la réponse ne révèle ni l'existence ni l'état d'un compte. Chaque tentative sur un compte existant est enregistrée dans l'historique de connexion, avec un motif d'échec (`BAD_CREDENTIALS`, `ACCOUNT_DISABLED`, `ACCOUNT_LOCKED`, `EMAIL_NOT_VERIFIED`). Trois mauvais mots de passe consécutifs sur un compte actif le verrouillent pour 24 h et envoient un e-mail d'alerte ; un verrouillage échu est levé à la tentative suivante.

## Données de l'utilisateur

`PUT /api/auth/{userId}/profile` et `GET /api/auth/{userId}/login-history` n'agissent que sur l'utilisateur authentifié : si `{userId}` n'est pas l'`id` de l'utilisateur de l'access token, la réponse est **403** (y compris pour un `id` qui n'existe pas). Récupérez l'`id` dans la réponse du login ou via `GET /api/auth/current-user`.

## Comptes et e-mails

- **Inscription** : le compte reçoit le rôle `ROLE_USER` (comme un compte OAuth2) ; un e-mail de confirmation est envoyé avec le lien `{app.base-url}/api/auth/confirm-email?token=…`. Si cet envoi échoue alors que la confirmation est exigée, l'inscription répond 500 et le compte n'est pas créé ; si elle n'est pas exigée, l'échec est seulement journalisé et le compte est créé. Par défaut, le compte ne peut se connecter qu'après avoir confirmé son e-mail (voir [Confirmation de l'e-mail](#confirmation-de-le-mail)).
- **Mot de passe oublié** : `POST /api/auth/forgot-password?email=…` répond toujours 200 avec le même texte, pour ne pas révéler quels e-mails ont un compte. Il n'envoie l'e-mail qu'à un compte local actif (rien pour un e-mail inconnu, un compte OAuth2 ou un compte désactivé ; un échec d'envoi est seulement journalisé). Cet e-mail contient le lien `{spring-boot-starter-auth.email.reset-password-url}?token=…` (défaut : `{app.base-url}/reset-password?token=…`) et le token lui-même. Ce lien s'ouvre en `GET` dans le navigateur : il doit mener à une page de **votre application cliente**, qui lit `token` dans l'URL, collecte le nouveau mot de passe et appelle `POST /api/auth/reset-password` avec `token` et `newPassword` (l'API n'accepte que `POST`). Le token est encodé dans l'URL ; si l'URL configurée a déjà des paramètres (`?lang=fr`), `token` y est ajouté (`&token=…`). Les URL contenant un token ne sont jamais journalisées. Pour un autre format de lien, remplacez `IEmailService`.
  **Attention** : `token` et `newPassword` sont des paramètres de requête, donc le nouveau mot de passe apparaît dans l'URL. Il peut se retrouver dans les journaux d'accès du serveur, d'un proxy inverse ou d'un équilibreur de charge. Configurez ces composants pour ne pas journaliser la chaîne de requête de `/api/auth/reset-password` (ni celle de `/api/auth/confirm-email`, qui porte un token).
- **Verrouillage** : un e-mail d'alerte cite `app.support.email`.
- **E-mails facultatifs** : sans `JavaMailSender` (aucun `spring.mail.host`), le starter démarre ; chaque e-mail est journalisé (WARN `No JavaMailSender configured…`) et n'est pas envoyé. Pour envoyer réellement, configurez `spring.mail.*`. Les modèles Thymeleaf sont `confirmation-email`, `reset-password-email` et `account-locked-email` ; pour d'autres contenus ou un autre canal, fournissez votre propre `IEmailService`.

## Remplacer un bean

Chaque bean du starter est déclaré `@ConditionalOnMissingBean` : déclarez un bean du même type dans votre application et celui du starter n'est pas créé.

| Type (ou nom) | Bean du starter |
|---|---|
| `SecurityFilterChain` | chaîne de sécurité (chemins publics, filtre JWT, 401, OAuth2) |
| `PasswordEncoder` | `BCryptPasswordEncoder` |
| `AuthenticationProvider`, `AuthenticationManager`, `UserDetailsService` | authentification par username / mot de passe sur la table `auth_users` |
| `IAuthService` | `AuthService` (login, inscription, refresh, logout, comptes) |
| `IEmailService` | `EmailService` (SMTP + Thymeleaf) |
| `JwtService` | émission et validation des access tokens |
| `RefreshTokenService` | émission, rotation et révocation des refresh tokens |
| `JwtAuthFilter`, bean nommé `jwtAuthFilterRegistration` | filtre qui lit `Authorization: Bearer …` (et désactivation de son enregistrement comme filtre servlet global) |
| `AuthController`, `RegistrationController`, `GlobalExceptionHandler` | contrôleurs et gestion des erreurs |
| `CustomOAuth2UserService`, `CustomOidcUserService`, `OAuth2AuthenticationSuccessHandler`, `OAuth2AuthenticationFailureHandler` | traitement OAuth2 et OpenID Connect |
| bean nommé `authStarterCorsFilter` (`FilterRegistrationBean<CorsFilter>`) | [CORS](#cors) |
| `OpenAPI` | description OpenAPI |
| `IPUtils` | adresse IP enregistrée dans l'historique |

Points d'attention :

- **Chaîne de sécurité** : la vôtre remplace entièrement celle du starter (chemins publics, filtre JWT, OAuth2). Réutilisez le bean `JwtAuthFilter` et la liste des chemins publics :

  ```java
  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthFilter jwtAuthFilter,
                                          AuthProperties authProperties) throws Exception {
      return http
              .csrf(csrf -> csrf.disable())
              .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
              .authorizeHttpRequests(auth -> auth
                      .requestMatchers(SecurityConfig.publicPaths(authProperties).toArray(String[]::new)).permitAll()
                      .anyRequest().authenticated())
              .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
              .build();
  }
  ```

- **`JwtService`** : un `JwtService` fourni par l'application hôte **contourne les `JwtClaimsCustomizer`** (ils ne sont appliqués que par celui du starter). Pour ajouter des claims, préférez un customizer.
- **`IAuthService`** : votre implémentation doit gérer `refresh(String)` et `logout(String)` selon les règles ci-dessus ; `OAuth2` utilise aussi `unlockWhenTimeExpired`.

## Ajouter des claims : `JwtClaimsCustomizer`

Déclarez un ou plusieurs beans `JwtClaimsCustomizer`. Chacun est appelé à chaque émission d'un access token (login, refresh, inscription, OAuth2), dans l'ordre `@Order`, avec l'utilisateur et la map mutable des claims, déjà remplie des claims standard.

```java
@Bean
@Order(1)
JwtClaimsCustomizer emailClaim() {
    return (user, claims) -> claims.put("email", user.getEmail());
}
```

- Claims **réservés** : `sub`, `iat`, `exp`, `roles`. Les modifier ou les retirer fait échouer l'émission. `iss` et tout autre claim peuvent être ajoutés ou remplacés.
- Les valeurs doivent être sérialisables en JSON ; une valeur `null` n'apparaît pas dans le token.
- Si un customizer lève une exception, touche un claim réservé ou ajoute une valeur non sérialisable, l'émission échoue (détail dans les logs) : le login et le refresh répondent **500** sans token, aucune lignée n'est ouverte et le refresh token présenté n'est pas consommé. À l'inscription, la réponse est **500** générique et le compte n'est pas créé (inscription transactionnelle) ; tant que la [confirmation de l'e-mail](#confirmation-de-le-mail) est exigée, l'inscription n'émet pas de token et n'appelle donc pas les customizers ; en OAuth2, la connexion est redirigée vers `failure-url`.
- Les customizers sont résolus à chaque émission : ils peuvent dépendre de beans du starter.

## OAuth2

Connexion avec Google ou GitHub (Facebook et Twitter ne sont pas pris en charge). Une connexion réussie émet la même paire que le login et ouvre une lignée.

Configuration :

```properties
spring-boot-starter-auth.oauth2.enabled=true
spring-boot-starter-auth.oauth2.success-url=https://app.example.com/oauth2/redirect
spring-boot-starter-auth.oauth2.failure-url=https://app.example.com/login

spring.security.oauth2.client.registration.google.client-id=${GOOGLE_CLIENT_ID}
spring.security.oauth2.client.registration.google.client-secret=${GOOGLE_CLIENT_SECRET}
spring.security.oauth2.client.registration.google.redirect-uri={baseUrl}/oauth2/callback/{registrationId}
```

- Le flux commence sur `GET /oauth2/authorize/{google|github}` ; le fournisseur rappelle `/oauth2/callback/{google|github}`. Déclarez donc `redirect-uri={baseUrl}/oauth2/callback/{registrationId}` dans la registration et la même URL dans la console du fournisseur (l'URL par défaut de Spring Boot, `/login/oauth2/code/…`, n'est pas celle du starter).
- **Google** : les scopes par défaut de Spring Boot (`openid`, `profile`, `email`) conviennent ; inutile de déclarer `scope`. Avec `openid`, la connexion passe par OpenID Connect (`CustomOidcUserService`), sinon par OAuth2 (`CustomOAuth2UserService`) : mêmes règles et même paire de tokens dans les deux cas. L'e-mail doit être vérifié chez Google (claim `email_verified`).
- **GitHub** : l'utilisateur doit avoir une adresse e-mail **publique** sur son profil, sinon la connexion est refusée.
- `oauth2.enabled=true` sans aucune registration fait échouer le démarrage avec un message explicite. Des registrations sans `oauth2.enabled=true` n'activent rien.
- **Comptes** : la première connexion crée un compte actif (même si l'inscription libre est désactivée), dont le `username` est l'e-mail et le rôle `ROLE_USER`, comme un compte local : `hasRole("USER")` vaut pour les deux. Un compte OAuth2 créé avant la 2.0 avec le rôle `USER` reçoit `ROLE_USER` à sa prochaine connexion (voir la [note de migration](docs/migration-1.x-vers-2.0.md#rôles)). Une connexion est refusée si cet e-mail est déjà le `username` d'un autre compte, s'il est déjà inscrit chez un autre fournisseur ou localement (pas de liaison de comptes), si le compte est désactivé ou verrouillé.
- **Livraison des tokens** : le navigateur est redirigé vers `success-url` avec `token`, `refreshToken`, `expiresIn` et `refreshExpiresIn` en **paramètres de requête** (mêmes noms et unités que la réponse du login). Ces URL finissent dans l'historique du navigateur et dans les logs du serveur qui les reçoit : utilisez https, lisez les paramètres puis effacez-les de l'URL. Un WARN est journalisé au démarrage pour toute URL de redirection en `http` vers un hôte autre que la boucle locale.
- **`redirect_uri`** : un paramètre `redirect_uri` n'est lu que sur la requête de callback ; dans le flux réel, le fournisseur ne le renvoie pas et rien ne le mémorise lors de `/oauth2/authorize`, donc la redirection se fait **toujours vers `success-url`**. S'il est présent, il n'est accepté que s'il correspond à une entrée de `authorized-redirect-uris` : même schéma, hôte et port, chemin identique ou sous-chemin, sans fragment, identifiants ni segment `..`. Liste vide : tout `redirect_uri` est refusé. Une entrée qui n'est pas une URL absolue `http(s)` valide fait échouer le démarrage.
- **Échec** : redirection vers `failure-url?error=OAuth2 authentication refused` ; la cause précise n'est que journalisée.

## CORS

Le starter n'applique **aucune** règle CORS aux routes de votre application : sa chaîne de sécurité utilise votre politique (bean `corsFilter`, bean `corsConfigurationSource` ou mappings CORS Spring MVC via un `WebMvcConfigurer`).

Pour ses propres endpoints (`/api/auth/**`), il n'autorise aucune origine par défaut. Listez vos origines pour activer son filtre CORS :

```properties
spring-boot-starter-auth.cors.allowed-origins=https://app.example.com,https://*.example.com
```

- Le filtre (bean `authStarterCorsFilter`) ne couvre que `/api/auth/**` et passe avant la chaîne de sécurité : les requêtes préalables (`OPTIONS`) vers les endpoints protégés reçoivent leur réponse sans token. Une origine non listée reçoit **403** sur une requête préalable.
- Les autres propriétés `spring-boot-starter-auth.cors.*` (méthodes, en-têtes, credentials, durée de cache) ne s'appliquent que si `allowed-origins` est défini.
- `allowed-origins=*` n'est accepté qu'avec `allow-credentials=false` : combiné à `allow-credentials=true` (défaut), le démarrage échoue avec un message qui nomme les deux propriétés.
- Les endpoints `/oauth2/**` sont des navigations (redirections), pas des appels XHR : ils ne sont pas couverts.
- Pour une autre politique sur `/api/auth/**`, déclarez votre propre bean nommé `authStarterCorsFilter`.

## Swagger UI

springdoc publie la documentation sur `/swagger-ui.html` et `/v3/api-docs`, chemins publics par défaut. Le titre, la description et la version viennent de `spring-boot-starter-auth.swagger.*` ; un schéma de sécurité « Bearer Authentication » permet d'essayer les endpoints protégés avec un access token.

En production, ne laissez pas la documentation publique sans le vouloir. Vous pouvez la désactiver avec `springdoc.api-docs.enabled=false` et `springdoc.swagger-ui.enabled=false`. Vous pouvez aussi la protéger par votre propre chaîne de sécurité (voir [Remplacer un bean](#remplacer-un-bean)), car ses chemins font partie des chemins publics par défaut du starter.

![swagger ui](swagger-ui.png)

## Schéma de base de données et purge

Le starter utilise quatre tables dans la base de l'application hôte : `auth_users`, `auth_user_roles`, `login_history` et `refresh_tokens`. Il n'embarque pas de migrations :

- laissez JPA les créer (`spring.jpa.hibernate.ddl-auto=update`) ;
- ou créez-les par vos migrations Flyway/Liquibase avec le DDL PostgreSQL ou MySQL de la [note de migration](docs/migration-1.x-vers-2.0.md#schéma-complet-20-nouvelle-installation-postgresql), vérifié par les tests contre le schéma généré par Hibernate.

Supprimer un utilisateur supprime ses lignes de `refresh_tokens` et de `login_history` (`ON DELETE CASCADE`). La table `auth_user_roles` n'a pas de cascade : une suppression par JPA (`UserRepository.delete…`) la vide, une suppression en SQL direct doit commencer par elle.

Le starter supprime les refresh tokens expirés ou utilisés d'une lignée au fil des rotations et des révocations, mais ne purge pas globalement la table : le dernier refresh token d'une lignée révoquée ou abandonnée reste en base. Planifiez cette requête (tâche `@Scheduled`, cron SQL…) :

<!-- sql:purge-refresh-tokens -->
```sql
DELETE FROM refresh_tokens
WHERE expires_at < CURRENT_TIMESTAMP
   OR revoked_at IS NOT NULL;
```

Elle conserve les refresh tokens déjà utilisés d'une lignée encore active : ils servent à détecter une réutilisation. Sous MySQL, Hibernate enregistre ces instants en UTC dans des colonnes `DATETIME(6)` : si le fuseau de la session MySQL n'est pas UTC, comparez à `UTC_TIMESTAMP(6)` au lieu de `CURRENT_TIMESTAMP`.

`login_history` reçoit une ligne par tentative de connexion : purgez-la selon votre politique de conservation (par exemple `DELETE FROM login_history WHERE timestamp < …`).

## Exemple de configuration complète

Toutes les propriétés du starter, avec Google, GitHub et SMTP. Les valeurs `${…}` viennent de variables d'environnement.

<!-- readme-example:complete -->
```properties
# --- Base de données (application hôte) ---
spring.datasource.url=jdbc:postgresql://localhost:5432/app
spring.datasource.username=app
spring.datasource.password=${DB_PASSWORD}
spring.jpa.hibernate.ddl-auto=update

# --- Tokens ---
spring-boot-starter-auth.jwt.secret=${JWT_SECRET}
spring-boot-starter-auth.jwt.access-token-ttl=10m
spring-boot-starter-auth.jwt.refresh-token-ttl=30d

# --- Chemins publics ajoutés à ceux du starter ---
spring-boot-starter-auth.security.public-paths=/api/public/**,/actuator/health

# --- Inscription libre (OAuth2 crée toujours les comptes à la première connexion) ---
spring-boot-starter-auth.registration.enabled=false

# --- OAuth2 (Google et GitHub) ---
spring-boot-starter-auth.oauth2.enabled=true
spring-boot-starter-auth.oauth2.success-url=https://app.example.com/oauth2/redirect
spring-boot-starter-auth.oauth2.failure-url=https://app.example.com/login
spring-boot-starter-auth.oauth2.authorized-redirect-uris=https://app.example.com/oauth2/redirect
spring.security.oauth2.client.registration.google.client-id=${GOOGLE_CLIENT_ID}
spring.security.oauth2.client.registration.google.client-secret=${GOOGLE_CLIENT_SECRET}
spring.security.oauth2.client.registration.google.redirect-uri={baseUrl}/oauth2/callback/{registrationId}
spring.security.oauth2.client.registration.github.client-id=${GITHUB_CLIENT_ID}
spring.security.oauth2.client.registration.github.client-secret=${GITHUB_CLIENT_SECRET}
spring.security.oauth2.client.registration.github.scope=user:email,read:user
spring.security.oauth2.client.registration.github.redirect-uri={baseUrl}/oauth2/callback/{registrationId}

# --- E-mails (facultatif : sans spring.mail.host, ils sont journalisés et non envoyés) ---
spring.mail.host=${SMTP_HOST}
spring.mail.port=587
spring.mail.username=${SMTP_USERNAME}
spring.mail.password=${SMTP_PASSWORD}
spring.mail.properties.mail.smtp.auth=true
spring.mail.properties.mail.smtp.starttls.enable=true
app.email.from=no-reply@example.com
app.support.email=support@example.com
app.base-url=https://api.example.com
spring-boot-starter-auth.email.reset-password-url=https://app.example.com/reset-password

# --- CORS (endpoints /api/auth/** du starter) ---
spring-boot-starter-auth.cors.allowed-origins=https://app.example.com
spring-boot-starter-auth.cors.allowed-methods=GET,POST,PUT,DELETE,PATCH,OPTIONS
spring-boot-starter-auth.cors.allowed-headers=Authorization,Content-Type
spring-boot-starter-auth.cors.exposed-headers=Authorization
spring-boot-starter-auth.cors.allow-credentials=false
spring-boot-starter-auth.cors.max-age=3600

# --- Swagger / OpenAPI ---
spring-boot-starter-auth.swagger.title=API de mon application
spring-boot-starter-auth.swagger.description=Authentification et ressources
spring-boot-starter-auth.swagger.version=2.0
```

Les deux exemples de ce README sont des fichiers de test (`src/test/resources/readme/`) : le test `ReadmeExamplesTest` vérifie que le README les reproduit à l'identique et que l'application hôte de test démarre avec chacun.

## Licence

MIT.
