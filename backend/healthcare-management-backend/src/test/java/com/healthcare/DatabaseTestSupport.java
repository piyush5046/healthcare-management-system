package com.healthcare;

import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Table;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
abstract class DatabaseTestSupport {
    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("app.invitation-outbox.encryption-key",
                () -> java.util.Base64.getEncoder().encodeToString(new byte[32]));
        String url = System.getenv("HEALTHCARE_MYSQL_TEST_URL");
        if (url == null) {
            registry.add("spring.flyway.enabled", () -> "false");
            return;
        }
        String username = System.getenv("HEALTHCARE_MYSQL_TEST_USERNAME");
        String password = System.getenv("HEALTHCARE_MYSQL_TEST_PASSWORD");
        if (!url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/healthcare_test_[a-z0-9]+(\\?.*)?")
                || !"healthcare_test".equals(username) || password == null || password.isBlank()) {
            throw new IllegalStateException("MySQL tests require an isolated local healthcare_test_* database and test account");
        }
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> username);
        registry.add("spring.datasource.password", () -> password);
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @AfterAll
    static void cleanMySqlTables(@Autowired DataSource dataSource, @Autowired EntityManagerFactory entityManagerFactory)
            throws SQLException {
        if (System.getenv("HEALTHCARE_MYSQL_TEST_URL") == null) {
            return;
        }
        List<String> tableNames = entityManagerFactory.getMetamodel().getEntities().stream()
                .map(entity -> entity.getJavaType().getAnnotation(Table.class))
                .map(table -> {
                    if (table == null || !table.name().matches("[A-Za-z0-9_]+")) {
                        throw new IllegalStateException("MySQL test cleanup requires explicit safe entity table names");
                    }
                    return table.name();
                }).distinct().toList();
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("SET FOREIGN_KEY_CHECKS = 0");
            try {
                for (String tableName : tableNames) {
                    statement.execute("DROP TABLE IF EXISTS `" + tableName + "`");
                }
                statement.execute("DROP TABLE IF EXISTS flyway_schema_history");
            } finally {
                statement.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
        }
    }
}
