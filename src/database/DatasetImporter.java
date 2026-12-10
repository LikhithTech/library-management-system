package database;

import utils.CsvParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Imports the Goodreads CSV catalogue into the books table.
 */
public final class DatasetImporter {
    private DatasetImporter() {
    }

    public static ImportResult importBooks(Path csvFile) throws IOException, SQLException {
        if (!Files.isRegularFile(csvFile)) {
            throw new IOException("Dataset not found: " + csvFile);
        }

        List<List<String>> records;
        try (BufferedReader reader = Files.newBufferedReader(csvFile, StandardCharsets.UTF_8)) {
            records = CsvParser.parse(reader);
        }

        if (records.isEmpty()) {
            throw new IOException("The dataset is empty");
        }

        Map<String, Integer> columns = new HashMap<>();
        List<String> header = records.get(0);
        for (int index = 0; index < header.size(); index++) {
            columns.put(header.get(index).trim(), index);
        }

        String[] required = {
                "bookID", "title", "authors", "average_rating", "isbn", "isbn13",
                "language_code", "publication_date", "publisher"
        };
        for (String name : required) {
            if (!columns.containsKey(name)) {
                throw new IOException("Required CSV column is missing: " + name);
            }
        }

        int numPagesIndex = -1;
        for (Map.Entry<String, Integer> entry : columns.entrySet()) {
            if (entry.getKey().replace(" ", "").equalsIgnoreCase("num_pages")) {
                numPagesIndex = entry.getValue();
                break;
            }
        }

        String insertSql = """
                INSERT OR IGNORE INTO books
                    (book_id, title, authors, isbn, isbn13, publisher,
                     publication_date, language_code, average_rating, num_pages,
                     total_copies, available_copies)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1, 1)
                """;

        int imported = 0;
        int skipped = 0;

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);

            try (PreparedStatement statement = connection.prepareStatement(insertSql)) {
                for (int recordIndex = 1; recordIndex < records.size(); recordIndex++) {
                    List<String> row = new ArrayList<>(records.get(recordIndex));

                    // Some Goodreads author fields contain an unquoted comma.
                    if (row.size() == 13) {
                        row.set(2, row.get(2) + "," + row.get(3));
                        row.remove(3);
                    }

                    if (row.size() != 12) {
                        skipped++;
                        continue;
                    }

                    String title = value(row, columns.get("title"));
                    String authors = value(row, columns.get("authors"));
                    String isbn = value(row, columns.get("isbn"));
                    String isbn13 = value(row, columns.get("isbn13"));

                    if (title.isEmpty() || isbn13.isEmpty()) {
                        skipped++;
                        continue;
                    }

                    Integer bookId = parseInteger(value(row, columns.get("bookID")));
                    if (bookId == null) {
                        skipped++;
                        continue;
                    }

                    statement.setInt(1, bookId);
                    statement.setString(2, title);
                    statement.setString(3, nullIfBlank(authors));
                    statement.setString(4, nullIfBlank(isbn));
                    statement.setString(5, isbn13);
                    statement.setString(6, nullIfBlank(value(row, columns.get("publisher"))));
                    statement.setString(7, nullIfBlank(value(row, columns.get("publication_date"))));
                    statement.setString(8, nullIfBlank(value(row, columns.get("language_code"))));
                    setDoubleOrNull(statement, 9, value(row, columns.get("average_rating")));

                    if (numPagesIndex >= 0) {
                        setIntegerOrNull(statement, 10, value(row, numPagesIndex));
                    } else {
                        statement.setNull(10, java.sql.Types.INTEGER);
                    }

                    if (statement.executeUpdate() == 1) {
                        imported++;
                    } else {
                        skipped++;
                    }
                }

                connection.commit();

                try (PreparedStatement logStatement = connection.prepareStatement(
                        "INSERT INTO activity_logs(activity_type, description) VALUES (?, ?)")) {
                    logStatement.setString(1, "DATASET_IMPORT");
                    logStatement.setString(2,
                            "Imported " + imported + " catalogue records; skipped " + skipped);
                    logStatement.executeUpdate();
                    connection.commit();
                }
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            }
        }

        return new ImportResult(imported, skipped);
    }

    private static String value(List<String> row, Integer index) {
        if (index == null || index < 0 || index >= row.size()) {
            return "";
        }
        return row.get(index).trim();
    }

    private static String nullIfBlank(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static Integer parseInteger(String value) {
        try {
            return Integer.valueOf(value);
        } catch (RuntimeException exception) {
            return null;
        }
    }

    private static void setDoubleOrNull(PreparedStatement statement, int parameter, String value)
            throws SQLException {
        try {
            statement.setDouble(parameter, Double.parseDouble(value));
        } catch (RuntimeException exception) {
            statement.setNull(parameter, java.sql.Types.REAL);
        }
    }

    private static void setIntegerOrNull(PreparedStatement statement, int parameter, String value)
            throws SQLException {
        try {
            statement.setInt(parameter, Integer.parseInt(value));
        } catch (RuntimeException exception) {
            statement.setNull(parameter, java.sql.Types.INTEGER);
        }
    }

    public record ImportResult(int imported, int skipped) {
    }
}
