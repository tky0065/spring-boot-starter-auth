package com.example.host;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le DDL de la note de migration correspond au schéma que JPA génère pour les entités du starter.
 * <p>
 * Hibernate écrit son script de création pour PostgreSQL et pour MySQL (dialecte forcé, aucune base réelle). Ce
 * script et chaque bloc SQL documenté sont exécutés dans une base H2 vierge au mode de compatibilité
 * correspondant, puis les deux schémas sont comparés via {@code INFORMATION_SCHEMA} : colonnes (nom, type,
 * longueur, précision, nullabilité, identité, valeurs d'énumération), contraintes (clé primaire, unicité, clés
 * étrangères avec table référencée et règle {@code ON DELETE}, {@code CHECK}) et index. Les noms de contraintes,
 * générés par hachage côté Hibernate, ne sont pas comparés ; ceux des index nommés par l'entité le sont.
 */
class MigrationDdlTest {

    private static final List<String> STARTER_TABLES =
            List.of("AUTH_USERS", "AUTH_USER_ROLES", "LOGIN_HISTORY", "REFRESH_TOKENS");

    private static final Path DDL_DIR = Path.of("target", "ddl");

    private static String hibernatePostgres;
    private static String hibernateMysql;

    @BeforeAll
    static void generateHibernateScripts() throws IOException {
        Files.createDirectories(DDL_DIR);
        hibernatePostgres = hibernateScript("org.hibernate.dialect.PostgreSQLDialect", "hibernate-postgresql.sql");
        hibernateMysql = hibernateScript("org.hibernate.dialect.MySQLDialect", "hibernate-mysql.sql");
    }

    private static String hibernateScript(String dialect, String fileName) throws IOException {
        Path target = DDL_DIR.resolve(fileName);
        Files.deleteIfExists(target);
        String prefix = "--spring.jpa.properties.";
        try (ConfigurableApplicationContext ignored = new SpringApplicationBuilder(HostApplication.class)
                .web(WebApplicationType.SERVLET)
                .properties("server.port=0")
                .run("--spring.jpa.hibernate.ddl-auto=none",
                        prefix + "hibernate.dialect=" + dialect,
                        prefix + "jakarta.persistence.schema-generation.database.action=none",
                        prefix + "jakarta.persistence.schema-generation.scripts.action=create",
                        prefix + "jakarta.persistence.schema-generation.scripts.create-target=" + target,
                        prefix + "hibernate.hbm2ddl.schema-generation.script.append=false")) {
            // le script est écrit au démarrage de l'EntityManagerFactory
        }
        String script = Files.readString(target, StandardCharsets.UTF_8);
        assertThat(script).containsIgnoringCase("create table refresh_tokens");
        return script;
    }

    @Test
    void postgresqlSchemaMatchesHibernate() throws SQLException {
        assertSameSchema("PostgreSQL", hibernatePostgres,
                MarkdownBlocks.block(MarkdownBlocks.MIGRATION, "ddl:schema-postgresql"), null);
    }

    @Test
    void mysqlSchemaMatchesHibernate() throws SQLException {
        assertSameSchema("MySQL", hibernateMysql,
                MarkdownBlocks.block(MarkdownBlocks.MIGRATION, "ddl:schema-mysql"), null);
    }

    @Test
    void postgresqlUpgradeOfA1xSchemaMatchesHibernate() throws SQLException {
        assertSameSchema("PostgreSQL", hibernatePostgres,
                MarkdownBlocks.block(MarkdownBlocks.MIGRATION, "ddl:upgrade-postgresql"), schema1x(hibernatePostgres));
    }

    @Test
    void mysqlUpgradeOfA1xSchemaMatchesHibernate() throws SQLException {
        assertSameSchema("MySQL", hibernateMysql,
                MarkdownBlocks.block(MarkdownBlocks.MIGRATION, "ddl:upgrade-mysql"), schema1x(hibernateMysql));
    }

    /**
     * La requête de purge du README supprime les refresh tokens expirés ou révoqués et garde les autres, y compris
     * ceux déjà utilisés d'une lignée active (nécessaires à la détection de réutilisation).
     */
    @Test
    void readmePurgeQueryDeletesExpiredAndRevokedRefreshTokensOnly() throws SQLException {
        try (Connection db = h2("PostgreSQL")) {
            execute(db, MarkdownBlocks.sqlStatements(hibernatePostgres));
            try (Statement statement = db.createStatement()) {
                statement.execute("insert into auth_users (id, account_non_locked, email_verified, enabled, "
                        + "failed_attempts) values (1, true, true, true, 0)");
            }
            OffsetDateTime now = OffsetDateTime.now();
            insertRefreshToken(db, "valid", now.plusDays(1), null, null);
            insertRefreshToken(db, "used-in-active-lineage", now.plusDays(1), now.minusMinutes(1), null);
            insertRefreshToken(db, "expired", now.minusMinutes(1), null, null);
            insertRefreshToken(db, "revoked", now.plusDays(1), null, now.minusMinutes(1));

            execute(db, MarkdownBlocks.sqlStatements(
                    MarkdownBlocks.block(MarkdownBlocks.README, "sql:purge-refresh-tokens")));

            assertThat(rows(db, "select token_hash from refresh_tokens order by token_hash"))
                    .containsExactly("used-in-active-lineage", "valid");
        }
    }

    /**
     * La requête de la note de migration donne {@code ROLE_USER} aux comptes OAuth2 qui avaient {@code USER}, sans
     * doublon (paire unique), sans toucher leurs autres rôles ni les comptes locaux.
     */
    @Test
    void postgresqlRoleNormalisationOnlyTouchesOAuth2Accounts() throws SQLException {
        assertRoleNormalisation("PostgreSQL", hibernatePostgres);
    }

    @Test
    void mysqlRoleNormalisationOnlyTouchesOAuth2Accounts() throws SQLException {
        assertRoleNormalisation("MySQL", hibernateMysql);
    }

    private static void assertRoleNormalisation(String mode, String hibernateScript) throws SQLException {
        try (Connection db = h2(mode)) {
            execute(db, MarkdownBlocks.sqlStatements(hibernateScript));
            execute(db, List.of(
                    user(1, "GOOGLE"), user(2, "GITHUB"), user(3, "LOCAL"), user(4, "GOOGLE"), user(5, null),
                    role(1, "USER"),
                    role(2, "USER"), role(2, "ROLE_USER"),
                    role(3, "USER"),
                    role(4, "USER"), role(4, "ROLE_ADMIN"),
                    role(5, "USER")));

            String sql = MarkdownBlocks.block(MarkdownBlocks.MIGRATION, "sql:normalise-oauth2-roles");
            execute(db, MarkdownBlocks.sqlStatements(sql));
            execute(db, MarkdownBlocks.sqlStatements(sql));

            assertThat(rows(db, "select auth_user_id, roles from auth_user_roles order by auth_user_id, roles"))
                    .containsExactly("1 | ROLE_USER", "2 | ROLE_USER", "3 | USER", "4 | ROLE_ADMIN",
                            "4 | ROLE_USER", "5 | USER");
        }
    }

    private static String user(int id, String provider) {
        return "insert into auth_users (id, account_non_locked, email_verified, enabled, failed_attempts, provider) "
                + "values (" + id + ", true, true, true, 0, " + (provider == null ? "null" : "'" + provider + "'")
                + ")";
    }

    private static String role(int userId, String role) {
        return "insert into auth_user_roles (auth_user_id, roles) values (" + userId + ", '" + role + "')";
    }

    /**
     * Schéma tel que la 1.x le laissait : sans {@code refresh_tokens}, et clé étrangère de {@code login_history}
     * sans {@code ON DELETE CASCADE} (même nom, généré par Hibernate).
     */
    private static List<String> schema1x(String hibernateScript) {
        List<String> statements = new ArrayList<>();
        for (String statement : MarkdownBlocks.sqlStatements(hibernateScript)) {
            String lower = statement.toLowerCase(Locale.ROOT);
            if (lower.contains("refresh_tokens")) {
                continue;
            }
            if (lower.contains("alter table") && lower.contains("login_history") && lower.contains("foreign key")) {
                assertThat(lower).contains("on delete cascade");
                statement = statement.replaceAll("(?i)\\s+on\\s+delete\\s+cascade", "");
            }
            statements.add(statement);
        }
        return statements;
    }

    private static void assertSameSchema(String mode, String hibernateScript, String documented, List<String> before)
            throws SQLException {
        try (Connection expectedDb = h2(mode); Connection documentedDb = h2(mode)) {
            execute(expectedDb, MarkdownBlocks.sqlStatements(hibernateScript));
            if (before != null) {
                execute(documentedDb, before);
            }
            execute(documentedDb, MarkdownBlocks.sqlStatements(documented));

            SchemaSnapshot expected = SchemaSnapshot.of(expectedDb);
            SchemaSnapshot actual = SchemaSnapshot.of(documentedDb);
            assertThat(expected.columns()).as("Hibernate schema").isNotEmpty();
            assertThat(actual.columns()).as("columns").containsExactlyElementsOf(expected.columns());
            assertThat(actual.enumValues()).as("enum values").containsExactlyElementsOf(expected.enumValues());
            assertThat(actual.constraints()).as("constraints").containsExactlyElementsOf(expected.constraints());
            assertThat(actual.indexes()).as("indexes").containsExactlyElementsOf(expected.indexes());
            assertThat(actual.namedIndexes()).as("named indexes").containsExactlyElementsOf(expected.namedIndexes());
        }
    }

    private static Connection h2(String mode) throws SQLException {
        return DriverManager.getConnection("jdbc:h2:mem:ddl-" + UUID.randomUUID() + ";MODE=" + mode, "sa", "");
    }

    private static void execute(Connection db, List<String> statements) throws SQLException {
        try (Statement statement = db.createStatement()) {
            for (String sql : statements) {
                try {
                    statement.execute(sql);
                } catch (SQLException e) {
                    throw new SQLException("Failed: " + sql, e);
                }
            }
        }
    }

    private static void insertRefreshToken(Connection db, String hash, OffsetDateTime expiresAt,
                                           OffsetDateTime usedAt, OffsetDateTime revokedAt) throws SQLException {
        try (PreparedStatement insert = db.prepareStatement("insert into refresh_tokens (token_hash, user_id, "
                + "lineage_id, created_at, expires_at, used_at, revoked_at) values (?, 1, ?, ?, ?, ?, ?)")) {
            insert.setString(1, hash);
            insert.setString(2, UUID.randomUUID().toString());
            insert.setObject(3, OffsetDateTime.now().minusDays(1));
            insert.setObject(4, expiresAt);
            insert.setObject(5, usedAt);
            insert.setObject(6, revokedAt);
            insert.executeUpdate();
        }
    }

    private static List<String> rows(Connection db, String query, Object... parameters) throws SQLException {
        try (PreparedStatement statement = db.prepareStatement(query)) {
            for (int i = 0; i < parameters.length; i++) {
                statement.setObject(i + 1, parameters[i]);
            }
            List<String> rows = new ArrayList<>();
            try (ResultSet resultSet = statement.executeQuery()) {
                int width = resultSet.getMetaData().getColumnCount();
                while (resultSet.next()) {
                    List<String> cells = new ArrayList<>();
                    for (int column = 1; column <= width; column++) {
                        cells.add(String.valueOf(resultSet.getObject(column)));
                    }
                    rows.add(String.join(" | ", cells));
                }
            }
            return rows;
        }
    }

    /**
     * Description d'un schéma H2 indépendante des noms de contraintes générés.
     */
    private record SchemaSnapshot(List<String> columns, List<String> enumValues, List<String> constraints,
                                  List<String> indexes, List<String> namedIndexes) {

        private static final String TABLES = "('" + String.join("', '", STARTER_TABLES) + "')";

        static SchemaSnapshot of(Connection db) throws SQLException {
            List<String> columns = rows(db, "select table_name, column_name, data_type, character_maximum_length, "
                    + "numeric_precision, datetime_precision, is_nullable, is_identity "
                    + "from information_schema.columns where table_schema = 'PUBLIC' and table_name in " + TABLES
                    + " order by table_name, column_name");
            List<String> enumValues = rows(db, "select c.table_name, c.column_name, e.value_name "
                    + "from information_schema.columns c join information_schema.enum_values e "
                    + "on e.object_schema = c.table_schema and e.object_name = c.table_name "
                    + "and e.object_type = 'TABLE' and e.enum_identifier = c.dtd_identifier "
                    + "where c.table_schema = 'PUBLIC' and c.table_name in " + TABLES
                    + " order by c.table_name, c.column_name, e.value_ordinal");
            List<String> constraints = rows(db, "select tc.table_name, tc.constraint_type, "
                    + "(select listagg(k.column_name, ',') within group (order by k.ordinal_position) "
                    + "   from information_schema.key_column_usage k "
                    + "   where k.constraint_schema = tc.constraint_schema "
                    + "   and k.constraint_name = tc.constraint_name) as cols, "
                    + "(select ref.table_name from information_schema.referential_constraints rc "
                    + "   join information_schema.table_constraints ref "
                    + "   on ref.constraint_schema = rc.unique_constraint_schema "
                    + "   and ref.constraint_name = rc.unique_constraint_name "
                    + "   where rc.constraint_schema = tc.constraint_schema "
                    + "   and rc.constraint_name = tc.constraint_name) as referenced_table, "
                    + "(select rc.delete_rule from information_schema.referential_constraints rc "
                    + "   where rc.constraint_schema = tc.constraint_schema "
                    + "   and rc.constraint_name = tc.constraint_name) as delete_rule, "
                    + "(select cc.check_clause from information_schema.check_constraints cc "
                    + "   where cc.constraint_schema = tc.constraint_schema "
                    + "   and cc.constraint_name = tc.constraint_name) as check_clause "
                    + "from information_schema.table_constraints tc "
                    + "where tc.table_schema = 'PUBLIC' and tc.table_name in " + TABLES
                    + " order by 1, 2, 3, 4, 5, 6");
            String indexColumns = "(select listagg(ic.column_name, ',') within group (order by ic.ordinal_position) "
                    + "   from information_schema.index_columns ic "
                    + "   where ic.index_schema = i.index_schema and ic.index_name = i.index_name)";
            List<String> indexes = rows(db, "select i.table_name, i.index_type_name, " + indexColumns
                    + " from information_schema.indexes i "
                    + "where i.table_schema = 'PUBLIC' and i.table_name in " + TABLES + " order by 1, 2, 3");
            List<String> namedIndexes = rows(db, "select i.table_name, i.index_name, " + indexColumns
                    + " from information_schema.indexes i where i.table_schema = 'PUBLIC' "
                    + "and i.table_name in " + TABLES + " and i.index_name like 'IDX\\_%' order by 1, 2");
            return new SchemaSnapshot(columns, enumValues, constraints, indexes, namedIndexes);
        }
    }
}
