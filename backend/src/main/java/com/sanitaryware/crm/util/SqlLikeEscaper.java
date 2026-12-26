package com.sanitaryware.crm.util;

/**
 * Escapes SQL/JPQL LIKE wildcard characters (backslash, percent, underscore)
 * so user search queries are matched literally when paired with {@code ESCAPE '\\'}.
 */
public final class SqlLikeEscaper {

    private SqlLikeEscaper() {
    }

    public static String escapeLike(String input) {
        if (input == null) {
            return "";
        }
        return input
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}
