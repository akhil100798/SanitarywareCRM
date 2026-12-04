package com.sanitaryware.crm.util;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Helper invoked exclusively by H2 Flyway migrations to drop system-generated
 * inline UNIQUE constraints created in early schema versions.
 */
public final class H2MigrationHelper {

    private H2MigrationHelper() {
    }

    public static void dropUniqueConstraintOnColumn(Connection conn, String tableName, String columnName)
            throws SQLException {
        String sql = """
                SELECT tc.CONSTRAINT_NAME
                FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                JOIN INFORMATION_SCHEMA.CONSTRAINT_COLUMN_USAGE ccu
                  ON tc.CONSTRAINT_NAME = ccu.CONSTRAINT_NAME
                 AND tc.TABLE_NAME = ccu.TABLE_NAME
                 AND tc.TABLE_SCHEMA = ccu.TABLE_SCHEMA
                WHERE tc.CONSTRAINT_TYPE = 'UNIQUE'
                  AND LOWER(tc.TABLE_NAME) = LOWER(?)
                  AND LOWER(ccu.COLUMN_NAME) = LOWER(?)
                """;
        List<String> constraintNames = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, tableName);
            ps.setString(2, columnName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    constraintNames.add(rs.getString(1));
                }
            }
        }
        String safeTable = tableName.replaceAll("[^A-Za-z0-9_]", "");
        for (String constraint : constraintNames) {
            String safeConstraint = constraint.replaceAll("[^A-Za-z0-9_]", "");
            try (Statement st = conn.createStatement()) {
                st.execute("ALTER TABLE " + safeTable + " DROP CONSTRAINT " + safeConstraint);
            }
        }
    }
}
