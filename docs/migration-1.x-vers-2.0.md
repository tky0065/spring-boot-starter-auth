# Migrer de la 1.x vers la 2.0

Cette note liste chaque changement cassant entre `spring-boot-starter-auth` 1.x (dernière version : 1.0.8) et 2.0.0, avec l'action à mener dans votre application hôte. La documentation de référence de la 2.0 est le [README](../README.md).

En résumé, pour la plupart des applications hôtes :

1. Passer l'application à Spring Boot 4.2 et Java 17 au minimum.
2. Déclarer la configuration que le starter fournissait à votre place (datasource, port, schéma), car il n'embarque plus d'`application.properties`.
3. Définir `spring-boot-starter-auth.jwt.secret` (au moins 32 octets) et supprimer les propriétés retirées.
4. Créer la table `refresh_tokens` et passer la clé étrangère de `login_history` en `ON DELETE CASCADE` (DDL plus bas), sauf si `ddl-auto` gère votre schéma.
5. Côté client : envoyer l'access token sur les endpoints désormais protégés, conserver le refresh token, appeler `POST /api/auth/refresh` et envoyer le refresh token au logout, traiter les codes 401/403 du login.
6. Lister les origines de vos fronts dans `spring-boot-starter-auth.cors.allowed-origins` (plus aucune origine autorisée par défaut) et déclarer votre propre politique CORS pour vos routes.
7. Marquer les comptes locaux existants comme confirmés (ou désactiver l'exigence) : par défaut, un compte dont l'e-mail n'est pas confirmé ne peut plus se connecter (voir [Confirmation de l'e-mail](#confirmation-de-le-mail)).
8. Donner le rôle `ROLE_USER` aux comptes OAuth2 existants (SQL dans [Rôles](#rôles)), ou les laisser le recevoir à leur prochaine connexion OAuth2.

Après la mise à jour, tous les tokens émis par la 1.x sont invalides (la clé de signature change) : les utilisateurs doivent se reconnecter une fois.

## Plateforme

| Changement | Action |
|---|---|
| Spring Boot 3.3.5 → **4.2.0** (Spring Security 7, Hibernate 7, Jackson 3, springdoc-openapi 3.2.1, JJWT 0.13 avec `jjwt-gson`). | Passer l'application hôte à Spring Boot 4.2.x et suivre le guide de migration de Spring Boot 4. Ne pas ajouter `jackson-databind` 2 pour le starter : il n'en dépend plus. |
| Bytecode Java 21 → **Java 17**. Testé avec Java 25. | Java 17 minimum. |
| Dépendance Maven : `io.github.tky0065:spring-boot-starter-auth:2.0.0`. | Mettre à jour la version. |
| H2 n'est plus une dépendance transitive (en 1.x, `com.h2database:h2` était en portée `runtime` et arrivait dans l'application hôte). La dépendance `jakarta.servlet-api` (portée `provided`, donc jamais transmise) a aussi été retirée du starter. | Déclarer le pilote JDBC de votre base (PostgreSQL, MySQL, H2…) dans votre application. Le conteneur de servlets vient de Spring Boot. |

## L'artefact n'est plus une application (ADR-0002)

| Changement | Action |
|---|---|
| Plus de classe `@SpringBootApplication` (`SpringBootStarterAuthApplication` supprimée). | Ne plus référencer cette classe (tests, `scanBasePackages`, etc.). |
| Plus d'`application.properties` dans le jar. En 1.x, selon l'ordre du classpath (par exemple quand l'hôte n'avait pas son propre `application.properties`), il s'appliquait à l'hôte et lui imposait, entre autres : `server.port=8082`, une base H2 en mémoire (`jdbc:h2:mem:testdb`, `sa`/`password`), `spring.jpa.hibernate.ddl-auto=update`, la console H2 (`/h2-console`), `spring.mail.host=localhost` et `port=1025`, `app.base-url=http://localhost:8082`, `app.email.from`, `app.support.email`, les chemins springdoc, la configuration Thymeleaf et Hikari. | Déclarer dans **votre** configuration ce dont vous dépendiez : port, datasource et pilote JDBC, `spring.jpa.hibernate.ddl-auto` (ou vos migrations), serveur SMTP, `app.*`. Sans `server.port`, l'application écoute sur 8080. |
| Aucune migration Flyway/Liquibase n'est embarquée. | Créer le schéma vous-même (DDL ci-dessous) ou laisser JPA le faire (`ddl-auto`). |

## Chargement par auto-configuration

| Changement | Action |
|---|---|
| Chargement par `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` (classe `AuthAutoConfiguration`). `spring.factories` est supprimé. | Rien, si vous ne faisiez qu'ajouter la dépendance. |
| Plus de `@ComponentScan("com.enokdev.spring_boot_starter_auth")` : les classes du starter ne portent plus `@Service`/`@Component` et sont déclarées comme beans `@ConditionalOnMissingBean`. | Retirer `com.enokdev.spring_boot_starter_auth` de vos `scanBasePackages` / `@ComponentScan` s'il y figurait (vous créeriez des doublons). Pour personnaliser, déclarer votre propre bean du même type (voir « Remplacer un bean » dans le README). |
| Les paquets d'entités et de dépôts du starter sont ajoutés aux paquets d'auto-configuration de l'hôte. Vous n'avez plus besoin de `@EntityScan` ni d'`@EnableJpaRepositories` pour eux. | Si vous gardez un `@EntityScan` ou un `@EnableJpaRepositories` explicite, il remplace la détection automatique : ajoutez-y `com.enokdev.spring_boot_starter_auth.entities` (entités) et `com.enokdev.spring_boot_starter_auth.repositories` (dépôts). |

## Propriétés

| 1.x | 2.0 | Action |
|---|---|---|
| `auth.jwt.secret`, `auth.jwt.expiration` (exigées par `@Value`, mais ignorées : la clé de signature était codée en dur) | supprimées | Les retirer. |
| `spring-boot-starter-auth.jwt.secret` (ignorée ; valeur par défaut publique ; décodée en Base64) | **obligatoire**, aucune valeur par défaut, lue comme une chaîne **UTF-8** d'au moins **32 octets** (256 bits). Absente ou trop courte : le démarrage échoue avec un message qui nomme la propriété. | Définir un secret aléatoire d'au moins 32 octets, par exemple `openssl rand -base64 48`. Un ancien secret Base64 est désormais lu tel quel (ses caractères), pas décodé. |
| `spring-boot-starter-auth.jwt.expiration` (millisecondes, ignorée : durée réelle 10 min) | supprimée (une valeur restante est ignorée en silence) | La remplacer par `spring-boot-starter-auth.jwt.access-token-ttl` (`Duration`, défaut `15m`) et `spring-boot-starter-auth.jwt.refresh-token-ttl` (`Duration`, défaut `7d`). |
| — | `spring-boot-starter-auth.security.public-paths` (liste, défaut vide) | Y déclarer les chemins de votre application qui doivent rester publics (voir « Endpoints protégés »). |
| — | `spring-boot-starter-auth.registration.enabled` (défaut `true`) | `false` pour fermer l'inscription libre. |
| — | `spring-boot-starter-auth.registration.require-email-verification` (défaut `true`) | `false` pour garder le comportement 1.x (compte utilisable sans confirmer son e-mail). Voir [Confirmation de l'e-mail](#confirmation-de-le-mail). |
| `app.email.from`, `app.base-url`, `app.support.email` (obligatoires : `@Value` sans valeur par défaut) | facultatives, défauts `no-reply@localhost`, `http://localhost:8080`, `support@localhost` | Les définir dès que vous envoyez des e-mails. `app.base-url` valait `http://localhost:8082` en 1.x. |
| — (le lien de l'e-mail de réinitialisation était `{app.base-url}/api/auth/reset-password?token=…` : un `GET` vers un endpoint qui n'accepte que `POST`, donc inutilisable) | `spring-boot-starter-auth.email.reset-password-url` (aucun défaut ; absente : `{app.base-url}/reset-password`). Le lien pointe vers cette page, avec `token` encodé en paramètre ; `POST /api/auth/reset-password` est inchangé. | Créer dans votre application cliente une page qui lit `token`, demande le nouveau mot de passe et appelle `POST /api/auth/reset-password` ; définir la propriété si cette page n'est pas `{app.base-url}/reset-password`. |
| `app.security.max-failed-attempts`, `app.security.lock-duration-hours` (documentées, jamais lues) | n'existent pas | Les retirer : le verrouillage reste fixé à 3 échecs et 24 h. |
| `app.oauth2.default-redirect-uri` (fichier d'exemple 1.x, jamais lue) | n'existe pas | La retirer ; utiliser `spring-boot-starter-auth.oauth2.success-url`. |
| `spring-boot-starter-auth.oauth2.*`, `spring-boot-starter-auth.swagger.*` | inchangées (noms et défauts) | Voir les changements de comportement OAuth2 plus bas. |
| `spring-boot-starter-auth.cors.allowed-origins` (défaut `*`) | **aucun défaut** ; `*` refusé au démarrage avec `allow-credentials=true` | Voir « CORS » plus bas. Les autres `spring-boot-starter-auth.cors.*` gardent noms et défauts. |

## Endpoints protégés et chemins publics

| Changement | Action |
|---|---|
| En 1.x, `/api/auth/**` était public en bloc : utilisateur courant, logout, profil et historique de connexion répondaient sans authentification. En 2.0 ils exigent un access token (`Authorization: Bearer …`) et répondent **401** sans lui. | Envoyer l'access token sur `GET /api/auth/current-user`, `POST /api/auth/logout`, `PUT /api/auth/{userId}/profile` et `GET /api/auth/{userId}/login-history`. |
| Chemins publics par défaut réduits à : login, inscription (si activée), refresh, confirmation d'e-mail, mot de passe oublié, réinitialisation, `/oauth2/**`, Swagger (`/v3/api-docs`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`) et `/error`. Ne sont plus publics : `/api/v1/auth/**`, `/api/test/**`, `/authenticate`, `/api/users/**`, `/v2/api-docs`, `/swagger-resources/**`, `/configuration/**`, `/webjars/**`. | Si des endpoints de votre application vivaient sous l'un de ces chemins et doivent rester publics, les ajouter à `spring-boot-starter-auth.security.public-paths`. |
| Une requête non authentifiée (ou avec un access token invalide ou expiré) vers un chemin protégé reçoit **401** sans corps. `/error` est public, pour qu'une erreur 400/404 d'un endpoint public ne devienne pas 401. | Traiter le 401 côté client (refresh puis nouvelle tentative, ou reconnexion). |
| Le README 1.x documentait des chemins erronés : `/api/users/{userId}/profile`, `/api/users/{userId}/login-history` et `/oauth2/authorization/{provider}`. Les vrais chemins étaient déjà, et restent, `/api/auth/{userId}/profile`, `/api/auth/{userId}/login-history` et `/oauth2/authorize/{provider}`. | Corriger vos clients s'ils suivaient l'ancien README. |
| `PUT /api/auth/{userId}/profile` et `GET /api/auth/{userId}/login-history` : un utilisateur ne peut agir que sur son propre `userId`, sinon **403** (y compris pour un `userId` inexistant). En 1.x, les `@PreAuthorize` étaient inertes : n'importe qui pouvait modifier le profil d'un autre. | Utiliser l'`id` de l'utilisateur authentifié (`GET /api/auth/current-user` ou champ `id` de la réponse du login). |

## Tokens : réponses et nouveaux endpoints

| Changement | Action |
|---|---|
| Le login renvoie une paire : `token` (access token JWT, 15 min par défaut au lieu de 10 min), `refreshToken` (valeur opaque), `expiresIn` et `refreshExpiresIn` (secondes), en plus de `id`, `type`, `username`, `roles`. | Stocker le refresh token côté client ; l'access token reste dans `token` (pas de renommage). |
| Nouveau `POST /api/auth/refresh` (`{"refreshToken": "…"}`) : rotation, l'ancien refresh token devient inutilisable. Présenter un refresh token déjà utilisé révoque toute la lignée (session) ; expiré, inconnu, révoqué ou utilisateur désactivé/verrouillé : **401**. | Rafraîchir l'access token au lieu de redemander le mot de passe ; toujours remplacer le refresh token stocké par celui de la réponse ; ne jamais réutiliser un ancien refresh token (deux refresh simultanés du même token = réutilisation = déconnexion). |
| `POST /api/auth/logout` exige un access token **et** un corps `{"refreshToken": "…"}` (sans corps : **400**). Il révoque la lignée de ce refresh token ; les autres sessions de l'utilisateur restent valides ; l'access token expire seul. | Envoyer le refresh token au logout, puis l'oublier côté client. |
| `POST /api/auth/forgot-password` ne révèle plus si un compte existe : toujours **200** avec le texte `If an account exists for this email, a password reset link has been sent` (en 1.x : 200 `Password reset email sent` pour un compte connu, **400** `User not found` pour un e-mail inconnu). L'e-mail ne part que pour un compte local actif : rien pour un compte OAuth2 ou désactivé. Un échec d'envoi est journalisé (ERROR) et ne change pas la réponse. | Ne plus déduire l'existence du compte de la réponse ; afficher un message neutre (« si un compte existe, un e-mail a été envoyé »). |
| La réinitialisation du mot de passe révoque toutes les sessions (lignées) de l'utilisateur. | Rien ; prévenir vos utilisateurs qu'ils seront déconnectés de leurs appareils. |
| L'inscription (`POST /api/auth/register`) ne renvoie un access token (seul, sans refresh token) que si `registration.require-email-verification=false` ; par défaut, elle n'en renvoie plus. | Après confirmation de l'e-mail, appeler le login pour obtenir une paire. |
| `POST /api/auth/register` : 400 pour un corps invalide, un e-mail déjà inscrit (`Email already registered`) ou un identifiant déjà pris (`Username already taken`, ou `Email or username already registered` pour un doublon concurrent) ; toute autre erreur (customizer qui échoue, envoi de l'e-mail de confirmation, base) donne un **500** générique (`An error occurred during registration`) et le compte n'est pas créé. En 1.x, toute erreur donnait 400 `Failed to register user`, compte parfois créé. | Traiter le 500 comme une erreur serveur ; ne plus dépendre du message `Failed to register user`. |

## Codes HTTP du login

| 1.x | 2.0 | Action |
|---|---|---|
| Mauvais mot de passe : **200** avec `message` (`Invalid credentials`) et sans token | **401**, corps `{"message": "Invalid username or password", …}` | Tester le code HTTP, pas la présence de `token`. |
| Utilisateur inconnu : **500** | **401**, même corps que pour un mauvais mot de passe | Idem. |
| Compte inactif ou verrouillé : **200** avec `message`, quel que soit le mot de passe | **403** (seulement si le mot de passe est correct ; sinon 401) | Afficher le motif (`Account is not activated…` / `Account is locked…`). |
| Autre erreur inattendue : 200 avec `message` | **500**, message générique | — |

Les échecs de connexion sont désormais enregistrés dans l'historique avec un motif (`BAD_CREDENTIALS`, `ACCOUNT_DISABLED`, `ACCOUNT_LOCKED`, `EMAIL_NOT_VERIFIED`). Seul un mauvais mot de passe sur un compte actif et non verrouillé compte pour le verrouillage.

## Confirmation de l'e-mail

En 1.x, la confirmation de l'e-mail n'avait aucun effet : tout compte était actif dès sa création (`prePersist` forçait `enabled = true`) et le lien de confirmation ne changeait rien à l'accès.

| Changement | Action |
|---|---|
| **Rupture** : par défaut (`registration.require-email-verification=true`), un compte local dont l'e-mail n'est pas confirmé (`email_verified = false`) ne peut plus se connecter : login **403** `Email not verified. Please check your email.` (seulement avec le bon mot de passe), refresh **401**. Cela touche **tous les comptes locaux 1.x existants** : en 1.x, `email_verified` restait toujours `false`. | Avant de déployer, soit marquer les comptes existants comme confirmés : `UPDATE auth_users SET email_verified = TRUE WHERE provider = 'LOCAL' OR provider IS NULL;` (MySQL : `= 1`), soit garder le comportement 1.x avec `spring-boot-starter-auth.registration.require-email-verification=false`. |
| `GET /api/auth/confirm-email?token=…` met désormais `email_verified` à vrai (en 1.x il mettait `enabled` à vrai, déjà vrai). Le token ne sert qu'une fois et n'expire pas. | Rien. |
| `enabled` est l'interrupteur de l'administration : vrai à l'inscription, il n'est plus écrasé à l'insertion (`prePersist` conserve aussi `email_verified`), et la confirmation de l'e-mail ne réactive pas un compte désactivé. | Si vous créez des utilisateurs vous-même, renseigner `enabled` et `emailVerified` (défauts : `true` et `false`) : un utilisateur local créé directement par le dépôt avec `emailVerified = false` reçoit désormais 403 au login tant que l'exigence est active. La règle s'applique au login et au refresh ; un access token déjà émis reste valide jusqu'à son expiration. |
| Comptes OAuth2 (Google, GitHub) : non concernés par la règle. | Rien. |

## Rôles

| Changement | Action |
|---|---|
| Les comptes OAuth2 reçoivent le rôle `ROLE_USER`, comme les comptes locaux (en 1.x : `USER`). Les autorités sont les rôles stockés, tels quels : `hasRole("USER")` vaut pour les deux origines, et le claim `roles` des access tokens est le même. | Remplacer `hasAuthority("USER")` par `hasRole("USER")` (ou `hasAuthority("ROLE_USER")`) dans vos règles. |
| Un compte OAuth2 existant qui a le rôle `USER` le voit remplacé par `ROLE_USER` à sa prochaine connexion OAuth2 (ses autres rôles sont conservés). Jusque-là, ses access tokens portent encore `USER`. | Pour tout normaliser d'un coup, exécuter le SQL ci-dessous (PostgreSQL et MySQL) ; il ne touche que les comptes OAuth2 (`provider` autre que `LOCAL`) et peut être rejoué. |

Les rôles stockés sont utilisés tels quels comme autorités, pour toutes les origines : en 1.x, les comptes OAuth2 recevaient un préfixe `ROLE_` ajouté à la volée. Un rôle que vous attribuez vous-même (par exemple à un compte OAuth2) doit donc porter son préfixe : stocker `ROLE_ADMIN` pour `hasRole("ADMIN")`.

Table `auth_user_roles` : colonnes `auth_user_id` et `roles`, paire unique.

<!-- sql:normalise-oauth2-roles -->
```sql
-- Ajouter ROLE_USER aux comptes OAuth2 qui ont USER (sans doublon)
INSERT INTO auth_user_roles (auth_user_id, roles)
SELECT r.auth_user_id, 'ROLE_USER'
FROM auth_user_roles r
JOIN auth_users u ON u.id = r.auth_user_id
WHERE r.roles = 'USER' AND u.provider <> 'LOCAL'
  AND NOT EXISTS (SELECT 1 FROM auth_user_roles x
                  WHERE x.auth_user_id = r.auth_user_id AND x.roles = 'ROLE_USER');
-- Puis retirer USER de ces comptes
DELETE FROM auth_user_roles
WHERE roles = 'USER'
  AND auth_user_id IN (SELECT id FROM auth_users WHERE provider <> 'LOCAL');
```

## API Java

| Changement | Action |
|---|---|
| `IAuthService.logout()` → `logout(String refreshToken)`. | Adapter vos implémentations et appels. |
| Nouvelle méthode `IAuthService.refresh(String refreshToken)`. | L'implémenter si vous fournissez votre propre `IAuthService`. |
| Constructeur d'`AuthService` : `(UserRepository, PasswordEncoder, JwtService, AuthenticationManager, LoginHistoryRepository, IEmailService, IPUtils, RefreshTokenService)` (confirmation d'e-mail exigée), ou le même suivi de `boolean requireEmailVerification` ; en 1.x il recevait `EmailService`, `JavaMailSender` et `TemplateEngine`. | Adapter les sous-classes ou instanciations manuelles. |
| `JwtService` n'est plus un `@Service` à `@Value` : constructeurs `JwtService(AuthProperties)`, `JwtService(AuthProperties, List<JwtClaimsCustomizer>)`, `JwtService(AuthProperties, ObjectProvider<JwtClaimsCustomizer>)`. | Adapter les sous-classes. Un `JwtService` fourni par l'hôte contourne les `JwtClaimsCustomizer`. |
| Nouveau point d'extension `JwtClaimsCustomizer` (claims ajoutés à chaque access token). Les claims `sub`, `iat`, `exp`, `roles` sont réservés. | Facultatif ; voir le README. |
| `OAuth2AuthenticationSuccessHandler`, `OAuth2AuthenticationFailureHandler` et `CustomOAuth2UserService` ont de nouveaux constructeurs. | Adapter les sous-classes ou remplacements. |
| Sans `JavaMailSender` (pas de `spring.mail.host`), le starter démarre : les e-mails sont journalisés (WARN) et ne sont pas envoyés. En 1.x, `AuthService` exigeait un `JavaMailSender` et le démarrage échouait sans lui. | Rien ; configurer `spring.mail.*` pour envoyer réellement. |

## OAuth2

| Changement | Action |
|---|---|
| OAuth2 fonctionne de nouveau (en 1.x : `ClassCastException` à chaque succès, comptes refusés à leur 2ᵉ connexion, token sans sujet). | — |
| Le succès redirige avec la paire complète en paramètres de requête : `token`, `refreshToken`, `expiresIn`, `refreshExpiresIn` (en 1.x : `token` seul). | Lire et stocker aussi `refreshToken` dans la page de redirection, puis effacer l'URL (historique du navigateur). Utiliser https. |
| `redirect_uri` : en 1.x, toute URI était acceptée si `authorized-redirect-uris` était vide, et la comparaison était un simple « commence par ». En 2.0 une URI n'est acceptée que si elle correspond à une entrée de la liste (même schéma, hôte et port ; chemin identique ou sous-chemin ; ni fragment, ni identifiants, ni `..`) ; liste vide = toujours refusée. Une entrée invalide fait échouer le démarrage. | Lister les URL exactes de vos frontends dans `authorized-redirect-uris`. Dans le flux réel, `redirect_uri` n'est pas transmis jusqu'au callback : la redirection se fait vers `success-url`. Configurez donc `success-url`. |
| Échec : redirection vers `failure-url` avec `error=OAuth2 authentication refused` (motif générique, la cause n'est que journalisée). | Ne pas dépendre du texte précis de l'erreur. |
| Les comptes OAuth2 ont désormais l'e-mail comme `username` (sujet des access tokens) ; les comptes 1.x sans `username` le reçoivent à leur prochaine connexion. Si cet e-mail est déjà le `username` d'un autre compte, ou déjà inscrit chez un autre fournisseur, la connexion est refusée (pas de liaison de comptes). | Vérifier les éventuels conflits `username` / e-mail dans vos données. |
| Google avec les scopes par défaut de Spring Boot (`openid` inclus) passe par OpenID Connect, désormais traité par le starter (`CustomOidcUserService`, nouveau bean remplaçable) avec les mêmes règles et la même paire de tokens. | Rien : inutile de déclarer `scope` pour Google. Pour personnaliser ce traitement, déclarer un bean qui étend `CustomOidcUserService` : un simple bean `OidcUserService` n'est plus utilisé par la chaîne du starter. |
| Google : `email_verified` doit être vrai. GitHub : l'utilisateur doit avoir une adresse e-mail publique. Un compte désactivé ou verrouillé est refusé. | Prévenir les utilisateurs concernés. |
| `oauth2.enabled=true` sans aucune `spring.security.oauth2.client.registration.*` fait échouer le démarrage avec un message explicite. | Déclarer au moins un fournisseur (Google ou GitHub ; Facebook et Twitter ne sont pas pris en charge). |
| Un WARN est journalisé au démarrage pour toute URL de redirection en `http` hors boucle locale. | Passer en https. |

## CORS

| Changement | Action |
|---|---|
| Le configurateur Spring MVC `authStarterCorsConfigurer` (toute origine sur **toutes** les routes, `/**`) est supprimé : le starter n'impose plus de politique CORS aux routes de votre application, et sa chaîne de sécurité utilise la vôtre (bean `corsFilter`, `corsConfigurationSource` ou mappings CORS Spring MVC). | Si votre front appelait vos propres endpoints en cross-origin grâce au starter, déclarer votre politique CORS (par exemple un `WebMvcConfigurer` avec `addCorsMappings`). Un bean `authStarterCorsConfigurer` que vous déclariez pour le neutraliser est désormais inutile. |
| Le `CorsFilter` du starter (bean `corsFilter`, `/api/**` et `/oauth2/**`, défaut `allowed-origins=*` avec credentials : toute origine reflétée avec credentials) est remplacé par le bean `authStarterCorsFilter`, limité à `/api/auth/**` et actif seulement si `spring-boot-starter-auth.cors.allowed-origins` est défini. Sans cette propriété, aucune origine n'est autorisée sur les endpoints du starter. | Lister les origines de vos fronts dans `spring-boot-starter-auth.cors.allowed-origins` (motifs acceptés, `https://*.example.com`). `*` n'est accepté qu'avec `spring-boot-starter-auth.cors.allow-credentials=false`, sinon le démarrage échoue. Pour remplacer la politique du starter, déclarer un bean nommé `authStarterCorsFilter` (un bean `CorsFilter` ne la remplace plus). |

## Base de données

Tables du starter en 2.0 : `auth_users` et `auth_user_roles` (inchangées), `login_history` (clé étrangère modifiée), `refresh_tokens` (nouvelle).

| Changement | Action |
|---|---|
| Nouvelle table `refresh_tokens` (hash SHA-256 des refresh tokens, lignées). | La créer (DDL ci-dessous), ou laisser `ddl-auto=update` le faire. |
| `login_history` est désormais réellement alimentée (en 1.x l'historique n'était jamais enregistré). | Prévoir sa croissance et sa purge (une ligne par tentative de connexion). |
| Supprimer un utilisateur supprime ses lignes de `login_history` et de `refresh_tokens` (`ON DELETE CASCADE`). `ddl-auto=update` ne modifie pas une clé étrangère existante. | Recréer la clé étrangère de `login_history` (DDL ci-dessous). Une suppression en SQL direct doit encore supprimer d'abord les lignes de `auth_user_roles` (pas de cascade sur cette table ; une suppression par JPA s'en charge). |
| Le starter ne purge pas globalement les refresh tokens expirés ou révoqués. | Planifier la requête de purge donnée dans le README. |

### Montée de version d'une base 1.x (PostgreSQL)

À placer dans une migration Flyway (`V…__spring_boot_starter_auth_2_0.sql`) ou un changeset Liquibase `sql`.

La clé étrangère de `login_history` a été nommée par Hibernate lors de la création de la table par `ddl-auto` ; son nom est en principe `FK77nhqfe2ci99k2uq6srodq77a`. Vérifiez-le d'abord :

```sql
SELECT conname FROM pg_constraint
WHERE conrelid = 'login_history'::regclass AND contype = 'f';
```

<!-- ddl:upgrade-postgresql -->
```sql
-- 1. Refresh tokens (ADR-0001)
CREATE TABLE refresh_tokens (
    id          BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    token_hash  VARCHAR(64) NOT NULL,
    user_id     BIGINT NOT NULL,
    lineage_id  VARCHAR(36) NOT NULL,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    used_at     TIMESTAMP(6) WITH TIME ZONE,
    revoked_at  TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE
);
CREATE INDEX idx_refresh_tokens_lineage ON refresh_tokens (lineage_id);

-- 2. L'historique de connexion est supprimé avec son utilisateur
ALTER TABLE login_history DROP CONSTRAINT FK77nhqfe2ci99k2uq6srodq77a;
ALTER TABLE login_history ADD CONSTRAINT fk_login_history_user
    FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE;
```

### Montée de version d'une base 1.x (MySQL)

Mêmes étapes ; les types diffèrent (`DATETIME(6)`, `AUTO_INCREMENT`). Nom de la clé étrangère à vérifier avec :

```sql
SELECT constraint_name FROM information_schema.referential_constraints
WHERE constraint_schema = DATABASE() AND table_name = 'login_history';
```

<!-- ddl:upgrade-mysql -->
```sql
CREATE TABLE refresh_tokens (
    id          BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    token_hash  VARCHAR(64) NOT NULL,
    user_id     BIGINT NOT NULL,
    lineage_id  VARCHAR(36) NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    expires_at  DATETIME(6) NOT NULL,
    used_at     DATETIME(6),
    revoked_at  DATETIME(6),
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE
) ENGINE=InnoDB;
CREATE INDEX idx_refresh_tokens_lineage ON refresh_tokens (lineage_id);

ALTER TABLE login_history DROP FOREIGN KEY FK77nhqfe2ci99k2uq6srodq77a;
ALTER TABLE login_history ADD CONSTRAINT fk_login_history_user
    FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE;
```

### Schéma complet 2.0 (nouvelle installation, PostgreSQL)

Pour une application hôte qui gère tout son schéma par migrations (`spring.jpa.hibernate.ddl-auto=validate` ou `none`) :

<!-- ddl:schema-postgresql -->
```sql
CREATE TABLE auth_users (
    id                       BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    username                 VARCHAR(255) UNIQUE,
    password                 VARCHAR(255),
    email                    VARCHAR(255) UNIQUE,
    first_name               VARCHAR(255),
    last_name                VARCHAR(255),
    name                     VARCHAR(255),
    image_url                VARCHAR(255),
    email_verified           BOOLEAN NOT NULL,
    provider                 VARCHAR(255) CHECK (provider IN ('LOCAL', 'GOOGLE', 'FACEBOOK', 'GITHUB', 'TWITTER')),
    provider_id              VARCHAR(255),
    created_at               TIMESTAMP(6),
    last_login               TIMESTAMP(6),
    enabled                  BOOLEAN NOT NULL,
    account_non_locked       BOOLEAN NOT NULL,
    failed_attempts          INTEGER NOT NULL,
    lock_time                TIMESTAMP(6),
    reset_token              VARCHAR(255),
    reset_token_expiry       TIMESTAMP(6),
    email_confirmation_token VARCHAR(255)
);

CREATE TABLE auth_user_roles (
    auth_user_id BIGINT NOT NULL,
    roles        VARCHAR(255),
    CONSTRAINT uk_auth_user_roles UNIQUE (auth_user_id, roles),
    CONSTRAINT fk_auth_user_roles_user FOREIGN KEY (auth_user_id) REFERENCES auth_users (id)
);

CREATE TABLE login_history (
    id             BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    user_id        BIGINT NOT NULL,
    timestamp      TIMESTAMP(6) NOT NULL,
    success        BOOLEAN NOT NULL,
    ip_address     VARCHAR(255),
    user_agent     VARCHAR(255),
    location       VARCHAR(255),
    failure_reason VARCHAR(255),
    session_id     VARCHAR(255),
    CONSTRAINT fk_login_history_user FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE
);

CREATE TABLE refresh_tokens (
    id          BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
    token_hash  VARCHAR(64) NOT NULL,
    user_id     BIGINT NOT NULL,
    lineage_id  VARCHAR(36) NOT NULL,
    created_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at  TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    used_at     TIMESTAMP(6) WITH TIME ZONE,
    revoked_at  TIMESTAMP(6) WITH TIME ZONE,
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE
);
CREATE INDEX idx_refresh_tokens_lineage ON refresh_tokens (lineage_id);
```

### Schéma complet 2.0 (nouvelle installation, MySQL)

<!-- ddl:schema-mysql -->
```sql
CREATE TABLE auth_users (
    id                       BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username                 VARCHAR(255),
    password                 VARCHAR(255),
    email                    VARCHAR(255),
    first_name               VARCHAR(255),
    last_name                VARCHAR(255),
    name                     VARCHAR(255),
    image_url                VARCHAR(255),
    email_verified           BIT NOT NULL,
    provider                 ENUM('FACEBOOK', 'GITHUB', 'GOOGLE', 'LOCAL', 'TWITTER'),
    provider_id              VARCHAR(255),
    created_at               DATETIME(6),
    last_login               DATETIME(6),
    enabled                  BIT NOT NULL,
    account_non_locked       BIT NOT NULL,
    failed_attempts          INTEGER NOT NULL,
    lock_time                DATETIME(6),
    reset_token              VARCHAR(255),
    reset_token_expiry       DATETIME(6),
    email_confirmation_token VARCHAR(255),
    CONSTRAINT uk_auth_users_username UNIQUE (username),
    CONSTRAINT uk_auth_users_email UNIQUE (email)
) ENGINE=InnoDB;

CREATE TABLE auth_user_roles (
    auth_user_id BIGINT NOT NULL,
    roles        VARCHAR(255),
    CONSTRAINT uk_auth_user_roles UNIQUE (auth_user_id, roles),
    CONSTRAINT fk_auth_user_roles_user FOREIGN KEY (auth_user_id) REFERENCES auth_users (id)
) ENGINE=InnoDB;

CREATE TABLE login_history (
    id             BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id        BIGINT NOT NULL,
    timestamp      DATETIME(6) NOT NULL,
    success        BIT NOT NULL,
    ip_address     VARCHAR(255),
    user_agent     VARCHAR(255),
    location       VARCHAR(255),
    failure_reason VARCHAR(255),
    session_id     VARCHAR(255),
    CONSTRAINT fk_login_history_user FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE refresh_tokens (
    id          BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    token_hash  VARCHAR(64) NOT NULL,
    user_id     BIGINT NOT NULL,
    lineage_id  VARCHAR(36) NOT NULL,
    created_at  DATETIME(6) NOT NULL,
    expires_at  DATETIME(6) NOT NULL,
    used_at     DATETIME(6),
    revoked_at  DATETIME(6),
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES auth_users (id) ON DELETE CASCADE
) ENGINE=InnoDB;
CREATE INDEX idx_refresh_tokens_lineage ON refresh_tokens (lineage_id);
```

Ces blocs sont vérifiés par le test `MigrationDdlTest` : chacun est exécuté dans une base H2 (mode PostgreSQL ou MySQL) et comparé, colonne par colonne (nom, type, longueur, précision, nullabilité, identité), contrainte par contrainte (clé primaire, unicité, clés étrangères et leur `ON DELETE`, `CHECK`) et index par index, au schéma que Hibernate génère pour les entités du starter avec le dialecte correspondant. Les noms de contraintes diffèrent volontairement (Hibernate les génère par hachage) ; seul le nom de l'index `idx_refresh_tokens_lineage` est imposé par l'entité.
