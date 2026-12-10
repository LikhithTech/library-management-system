package dao;

import database.DBConnection;
import utils.PasswordUtils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;

/**
 * Reads and creates administrators in the SQLite database.
 */
public final class AdminDAO {

    public boolean hasAdminAccounts() throws SQLException {
        String sql = "SELECT 1 FROM admin LIMIT 1";
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            return resultSet.next();
        }
    }

    public boolean createAdmin(String username, char[] password) throws SQLException {
        String cleanUsername = username == null ? "" : username.trim();
        if (password == null) {
            return false;
        }
        if (cleanUsername.isEmpty() || password.length < 8) {
            Arrays.fill(password, '\0');
            return false;
        }
        String passwordHash = PasswordUtils.hash(password);
        String sql = "INSERT INTO admin(username, password_hash) VALUES (?, ?)";

        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, cleanUsername);
            statement.setString(2, passwordHash);
            return statement.executeUpdate() == 1;
        }
    }

    public boolean authenticate(String username, char[] password) throws SQLException {
        String cleanUsername = username == null ? "" : username.trim();
        if (cleanUsername.isEmpty() || password == null || password.length == 0) {
            if (password != null) {
                Arrays.fill(password, '\0');
            }
            return false;
        }

        String sql = "SELECT password_hash FROM admin WHERE username = ?";
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, cleanUsername);

            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    java.util.Arrays.fill(password, '\0');
                    return false;
                }

                String storedHash = resultSet.getString("password_hash");
                return PasswordUtils.verify(password, storedHash);
            }
        }
    }
}
