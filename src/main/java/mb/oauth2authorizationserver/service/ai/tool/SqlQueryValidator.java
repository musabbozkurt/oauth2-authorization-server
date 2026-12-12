package mb.oauth2authorizationserver.service.ai.tool;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Accepts only a single plain SELECT over allow-listed tables that never mentions a sensitive column.
 * This is defense in depth: production should also connect with a read-only database user.
 */
public class SqlQueryValidator {

    private static final Set<String> ALLOWED_TABLES = Set.of("users", "authorities", "users_authorities", "client", "user_login_attempts");
    private static final List<String> BLOCKED_WORDS = List.of("password", "client_secret", "token", "secret", "outfile", "dumpfile", "sleep", "benchmark", "load_file", "for update", "lock in share mode");
    private static final Pattern TABLE_REFERENCE = Pattern.compile("\\b(?:from|join)\\s+([a-z0-9_.`]+)");
    private static final Pattern INTO = Pattern.compile("\\binto\\b");
    private static final Pattern STAR = Pattern.compile("(?<!count\\()\\*");

    /**
     * @return the normalized SQL to run
     * @throws IllegalArgumentException when the statement is not allowed
     */
    public String validate(String sql) {
        if (sql == null || sql.isBlank()) {
            throw new IllegalArgumentException("SQL must not be empty");
        }
        String normalized = sql.strip();
        String lower = normalized.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("select")) {
            throw new IllegalArgumentException("Only SELECT statements are allowed");
        }
        if (lower.contains(";") || lower.contains("--") || lower.contains("/*") || lower.contains("#")) {
            throw new IllegalArgumentException("Multiple statements and comments are not allowed");
        }
        if (STAR.matcher(lower.replace("count(*)", "count(")).find()) {
            throw new IllegalArgumentException("Select explicit columns instead of *");
        }
        for (String word : BLOCKED_WORDS) {
            if (lower.contains(word)) {
                throw new IllegalArgumentException("Query mentions a forbidden keyword or column: " + word);
            }
        }
        if (INTO.matcher(lower).find()) {
            throw new IllegalArgumentException("Query mentions a forbidden keyword or column: into");
        }
        validateTables(lower);
        return normalized;
    }

    private void validateTables(String lower) {
        Matcher matcher = TABLE_REFERENCE.matcher(lower);
        boolean found = false;
        while (matcher.find()) {
            found = true;
            String table = matcher.group(1).replace("`", "");
            table = table.substring(table.lastIndexOf('.') + 1);
            if (!ALLOWED_TABLES.contains(table)) {
                throw new IllegalArgumentException("Table is not allowed: " + table);
            }
        }
        if (!found) {
            throw new IllegalArgumentException("Query must read from an allowed table: " + ALLOWED_TABLES);
        }
    }
}
