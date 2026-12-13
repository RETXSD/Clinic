package org.example.clinic.database;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class GeneratedColumnCompatibilityTest {
    private static final Pattern SQL_LINE_COMMENT = Pattern.compile("(?m)--[^\\r\\n]*");
    private static final Pattern STORED_GENERATED_COLUMN = Pattern.compile(
            "(?is)\\bGENERATED\\s+ALWAYS\\s+AS\\s*\\(.*?\\)\\s*(?:STORED|PERSISTENT)\\b");
    private static final String FAILURE_MESSAGE = "Generated columns over columns with ON DELETE CASCADE or "
            + "ON DELETE SET NULL must be VIRTUAL; MySQL 8 and newer MariaDB versions reject STORED/PERSISTENT "
            + "generated columns when their base columns are affected by referential actions.";

    @Test
    void schemaAndMigrationsDoNotDeclareStoredGeneratedColumns() throws IOException {
        List<Path> sqlFiles = new ArrayList<>();
        sqlFiles.add(Path.of("database", "schema.sql"));
        try (Stream<Path> migrations = Files.list(Path.of("database", "migrations"))) {
            sqlFiles.addAll(migrations
                    .filter(path -> path.getFileName().toString().endsWith(".sql"))
                    .toList());
        }

        for (Path sqlFile : sqlFiles) {
            String sql = Files.readString(sqlFile, StandardCharsets.UTF_8);
            String withoutComments = SQL_LINE_COMMENT.matcher(sql).replaceAll("");
            assertThat(STORED_GENERATED_COLUMN.matcher(withoutComments).find())
                    .as("%s: %s", sqlFile, FAILURE_MESSAGE)
                    .isFalse();
        }
    }
}
