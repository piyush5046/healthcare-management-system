package com.healthcare.config;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class NotificationSchemaUpgrade implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(NotificationSchemaUpgrade.class);
    private final DataSource dataSource;

    public NotificationSchemaUpgrade(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            if (!"MySQL".equals(connection.getMetaData().getDatabaseProductName())) return;
            try (Statement statement = connection.createStatement();
                 ResultSet column = statement.executeQuery(
                         "SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, IS_NULLABLE, COLUMN_DEFAULT " +
                                 "FROM information_schema.columns WHERE table_schema = DATABASE() " +
                                 "AND table_name = 'notifications' AND column_name = 'type'")) {
                if (!column.next()) throw new IllegalStateException("Notification type column not found");
                if (!"enum".equalsIgnoreCase(column.getString("DATA_TYPE"))) return;
                if (column.getLong("CHARACTER_MAXIMUM_LENGTH") > 32
                        || !"NO".equals(column.getString("IS_NULLABLE"))
                        || column.getString("COLUMN_DEFAULT") != null) {
                    throw new IllegalStateException("Notification type column requires a manual schema migration");
                }
            }
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE notifications MODIFY COLUMN type VARCHAR(32) NOT NULL");
            }
            log.info("Upgraded legacy MySQL notification types to VARCHAR(32)");
        }
    }
}
