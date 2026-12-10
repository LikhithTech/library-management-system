package services;

import dao.TransactionDAO;
import database.DBConnection;
import models.Transaction;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

/**
 * Application rules for issuing books and configuring the loan period.
 */
public final class LibraryService {
    private static final String BORROWING_PERIOD_KEY = "borrowing_period_days";
    private final TransactionDAO transactionDAO = new TransactionDAO();

    public Transaction issueBook(String memberId, int bookId) throws SQLException {
        return issueBook(memberId, bookId, getBorrowingPeriodDays());
    }

    public Transaction issueBook(String memberId, int bookId, int borrowingDays)
            throws SQLException {
        return transactionDAO.issueBook(memberId, bookId, borrowingDays);
    }

    public int getBorrowingPeriodDays() throws SQLException {
        String sql = "SELECT setting_value FROM library_settings WHERE setting_key = ?";
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, BORROWING_PERIOD_KEY);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("Borrowing period setting is missing.");
                }
                try {
                    int days = Integer.parseInt(resultSet.getString("setting_value"));
                    if (days < 1 || days > 365) {
                        throw new SQLException("Borrowing period setting must be 1-365 days.");
                    }
                    return days;
                } catch (NumberFormatException exception) {
                    throw new SQLException("Borrowing period setting is invalid.", exception);
                }
            }
        }
    }

    public DateWindow getDateWindow(int days) throws SQLException {
        if (days < 1 || days > 365) {
            throw new IllegalArgumentException("Borrowing period must be between 1 and 365 days.");
        }
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT date('now') AS issue_date, date('now', ?) AS due_date")) {
            statement.setString(1, "+" + days + " days");
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("Could not calculate the issue due date.");
                }
                return new DateWindow(
                        LocalDate.parse(resultSet.getString("issue_date")),
                        LocalDate.parse(resultSet.getString("due_date")));
            }
        }
    }

    public void setBorrowingPeriodDays(int days) throws SQLException {
        if (days < 1 || days > 365) {
            throw new IllegalArgumentException("Borrowing period must be between 1 and 365 days.");
        }
        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement setting = connection.prepareStatement("""
                        INSERT INTO library_settings(setting_key, setting_value)
                        VALUES (?, ?)
                        ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
                        """)) {
                    setting.setString(1, BORROWING_PERIOD_KEY);
                    setting.setString(2, Integer.toString(days));
                    setting.executeUpdate();
                }
                try (PreparedStatement activity = connection.prepareStatement("""
                        INSERT INTO activity_logs(activity_type, description)
                        VALUES ('BORROWING_PERIOD_UPDATED', ?)
                        """)) {
                    activity.setString(1, "Borrowing period set to " + days + " days");
                    activity.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public record DateWindow(LocalDate issueDate, LocalDate dueDate) {
    }
}
