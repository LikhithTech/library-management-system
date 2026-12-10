package dao;

import database.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads dashboard summaries and recent activities from SQLite.
 */
public final class DashboardDAO {
    private static final String STATISTICS_SQL = """
            SELECT
                (SELECT COUNT(*) FROM books) AS total_titles,
                (SELECT COALESCE(SUM(total_copies), 0) FROM books) AS total_copies,
                (SELECT COALESCE(SUM(available_copies), 0) FROM books) AS available_books,
                (SELECT COUNT(*) FROM issued_books WHERE status IN ('ISSUE', 'OVERDUE')) AS issued_books,
                (SELECT COUNT(*) FROM issued_books WHERE status = 'RETURNED') AS returned_books,
                (SELECT COUNT(*) FROM members) AS registered_members,
                (SELECT COUNT(*) FROM issued_books
                    WHERE status IN ('ISSUE', 'OVERDUE') AND due_date < date('now')) AS overdue_books,
                (SELECT COALESCE(SUM(fine_amount_cents - paid_amount_cents), 0)
                    FROM fines WHERE fine_amount_cents > paid_amount_cents) AS outstanding_fines_cents
            """;

    public Statistics loadStatistics() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(STATISTICS_SQL);
             ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("Dashboard statistics query returned no result.");
            }

            return new Statistics(
                    resultSet.getLong("total_titles"),
                    resultSet.getLong("total_copies"),
                    resultSet.getLong("available_books"),
                    resultSet.getLong("issued_books"),
                    resultSet.getLong("returned_books"),
                    resultSet.getLong("registered_members"),
                    resultSet.getLong("overdue_books"),
                    resultSet.getLong("outstanding_fines_cents") / 100.0);
        }
    }

    public List<Activity> loadRecentActivities(int limit) throws SQLException {
        if (limit < 1) {
            throw new IllegalArgumentException("Activity limit must be positive.");
        }

        String sql = """
                SELECT activity_type, description, created_at
                FROM activity_logs
                ORDER BY log_id DESC
                LIMIT ?
                """;
        List<Activity> activities = new ArrayList<>();

        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, limit);

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    activities.add(new Activity(
                            resultSet.getString("activity_type"),
                            resultSet.getString("description"),
                            resultSet.getString("created_at")));
                }
            }
        }

        return activities;
    }

    public record Statistics(
            long totalTitles,
            long totalCopies,
            long availableBooks,
            long issuedBooks,
            long returnedBooks,
            long registeredMembers,
            long overdueBooks,
            double outstandingFines) {
    }

    public record Activity(String type, String description, String createdAt) {
    }
}
