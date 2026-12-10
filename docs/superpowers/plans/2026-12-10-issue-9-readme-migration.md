# Plan — #9 README 2.0 et note de migration 1.x → 2.0

Issue : tky0065/spring-boot-starter-auth#9 (epic #1). Spec : `docs/specs/2026-12-10-version-2-0-0.md`. Branche `issue-9-readme-migration` (base `master` fd96a4c). Autonomie : autopilot (issue = spécification approuvée).

## Critères d'acceptation

1. Chaque propriété de la 2.0 est documentée avec son défaut.
2. La note de migration liste chaque changement cassant et l'action correspondante.
3. Le DDL de la table des refresh tokens correspond au schéma généré par JPA.
4. Les exemples de configuration du README démarrent l'application hôte de test.

## Sources relues

Code de `src/main` (propriétés typées, `@Value`, contrôleurs, services, entités, OAuth2), état 1.x (`0c05ca6`, version 1.0.8 : `application.properties` embarqué, `auth.jwt.*`, liste blanche), commentaires de livraison de #2 #3 #4 #5 #6 #7 #8 #12 #13, ADR-0001/0002, GLOSSARY.

## Tâches

1. **Exemples testés** — `src/test/resources/readme/minimal.properties` et `complete.properties`, recopiés tels quels dans le README entre marqueurs `<!-- readme-example:NOM -->`. `ReadmeExamplesTest` : le README contient chaque fichier ; l'application hôte de test démarre avec chacun (`spring.config.location` = le fichier seul ; seules la datasource H2 et les variables d'environnement `${…}` sont fournies par le test) ; le login répond (401 pour un inconnu) et les propriétés liées valent celles de l'exemple.
2. **Exhaustivité des propriétés** — `ReadmeExamplesTest` liste les propriétés de `AuthProperties` / `OAuth2Properties` (réflexion) et les clés `@Value` de `src/main` ; chacune doit apparaître dans le README.
3. **DDL** — note de migration avec blocs SQL marqués (`<!-- ddl:… -->`) : schéma complet PostgreSQL et MySQL, montée de version 1.x (création de `refresh_tokens` + FK `ON DELETE CASCADE` de `login_history`). `MigrationDdlTest` : Hibernate génère le script de création pour PostgreSQL et MySQL (`jakarta.persistence.schema-generation.scripts.*`, fichier sous `target/`) ; script Hibernate et DDL documenté sont exécutés chacun dans une base H2 vierge au mode correspondant ; comparaison de `INFORMATION_SCHEMA` (colonnes : nom, type, longueur, précision, nullabilité, identité ; contraintes PK/UNIQUE/FK avec colonnes et règle de suppression ; CHECK ; index nommés). La requête de purge du README est exécutée sur le schéma JPA.
4. **README 2.0** (français, comme le README actuel) — installation Spring Boot 4.2.0 / Java 17+, propriétés avec défauts, endpoints, chemins publics, inscription, tokens, codes d'échec, propriété des données, e-mails optionnels, remplacement des beans, `JwtClaimsCustomizer`, OAuth2, CORS, Swagger, schéma et purge, lien vers la migration.
5. **Note de migration** `docs/migration-1.x-vers-2.0.md` — chaque changement cassant + action.
6. **Fichiers obsolètes** — `oauth2-example.properties` et `spring-boot-starter-auth-example.yml` (propriétés 1.x non lues, Facebook non supporté) supprimés au profit des exemples testés du README. Pas de CHANGELOG dans le dépôt : nouveautés résumées dans le README.

## Validation

`JAVA_HOME=~/.sdkman/candidates/java/25.0.5.0+8-tem mvn clean verify` : 120 tests existants + nouveaux, 0 échec.

## Hors périmètre

Aucun changement de comportement du code principal ; les anomalies relevées pendant la relecture sont signalées, pas corrigées.
