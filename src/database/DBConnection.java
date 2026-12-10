package database;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Opens SQLite database connections for the library application.
 */
public final class DBConnection {
    private DBConnection() {
    }

    public static Connection getConnection() throws SQLException {
        String configuredDatabase = System.getProperty("library.db.path");
        Path databaseFile;
        if (configuredDatabase != null && !configuredDatabase.isBlank()) {
            databaseFile = Paths.get(configuredDatabase).toAbsolutePath().normalize();
        } else {
            databaseFile = findProjectRoot().resolve("database").resolve("library.db")
                    .toAbsolutePath().normalize();
        }
        Path databaseDirectory = databaseFile.getParent();
        if (databaseDirectory == null) {
            throw new SQLException("Database path must include a parent directory.");
        }

        try {
            Files.createDirectories(databaseDirectory);
        } catch (java.io.IOException exception) {
            throw new SQLException("Could not create the database directory", exception);
        }

        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile);

        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA busy_timeout = 5000");
        } catch (SQLException exception) {
            connection.close();
            throw exception;
        }

        return connection;
    }

    private static Path findProjectRoot() {
        Path current = Paths.get("").toAbsolutePath().normalize();

        if (Files.isDirectory(current.resolve("database"))
                && Files.isDirectory(current.resolve("src"))) {
            return current;
        }

        if (Files.isDirectory(current.resolve(".."))
                && Files.isDirectory(current.resolve("../database"))
                && Files.isDirectory(current.resolve("../src"))) {
            return current.resolve("..").toAbsolutePath().normalize();
        }

        return current;
    }
}
