# Le starter n'embarque ni application, ni configuration, ni migrations

En 2.0 l'artefact publié ne contient plus de `@SpringBootApplication`, plus de `application.properties` (port, datasource, ddl-auto) et aucune migration Flyway/Liquibase : ils écrasaient ou contraignaient la configuration de l'application hôte. Les valeurs par défaut vivent dans les propriétés typées du starter, tout bean est remplaçable, et le schéma (y compris la table des refresh tokens) est créé par JPA dans l'application hôte, le DDL étant fourni dans la note de migration pour qui gère ses propres migrations.
