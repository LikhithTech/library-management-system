package dao;

import database.DBConnection;
import models.Member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Database access for member registration, updates, status, and history.
 */
public final class MemberDAO {
    public PageResult search(String query, int page, int pageSize) throws SQLException {
        if (page < 0 || pageSize < 1 || pageSize > 500) {
            throw new IllegalArgumentException("Invalid pagination values.");
        }

        String cleanQuery = query == null ? "" : query.trim();
        String pattern = "%" + escapeLike(cleanQuery) + "%";
        String filter = """
                WHERE ? = ''
                   OR lower(member_id) LIKE lower(?) ESCAPE '\\'
                   OR lower(name) LIKE lower(?) ESCAPE '\\'
                   OR lower(COALESCE(department, '')) LIKE lower(?) ESCAPE '\\'
                   OR lower(COALESCE(email, '')) LIKE lower(?) ESCAPE '\\'
                   OR lower(COALESCE(phone, '')) LIKE lower(?) ESCAPE '\\'
                """;
        String countSql = "SELECT COUNT(*) FROM members " + filter;
        String pageSql = "SELECT member_id, name, department, email, phone, "
                + "registration_date, status FROM members " + filter
                + " ORDER BY name COLLATE NOCASE, member_id LIMIT ? OFFSET ?";

        try (Connection connection = DBConnection.getConnection()) {
            long total;
            try (PreparedStatement statement = connection.prepareStatement(countSql)) {
                bindSearch(statement, cleanQuery, pattern);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new SQLException("Member count query returned no result.");
                    }
                    total = resultSet.getLong(1);
                }
            }

            List<Member> members = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(pageSql)) {
                bindSearch(statement, cleanQuery, pattern);
                statement.setInt(7, pageSize);
                statement.setLong(8, (long) page * pageSize);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        members.add(readMember(resultSet));
                    }
                }
            }
            return new PageResult(members, total);
        }
    }

    public Member findById(String memberId) throws SQLException {
        String sql = """
                SELECT member_id, name, department, email, phone, registration_date, status
                FROM members WHERE member_id = ?
                """;
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, memberId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readMember(resultSet) : null;
            }
        }
    }

    public Member create(String name, String department, String email, String phone)
            throws SQLException {
        validate(name, email, phone);
        String memberId = generateMemberId();
        String sql = """
                INSERT INTO members(member_id, name, department, email, phone, status)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE')
                """;

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setString(1, memberId);
                    statement.setString(2, name.trim());
                    statement.setString(3, blankToNull(department));
                    statement.setString(4, blankToNull(email));
                    statement.setString(5, blankToNull(phone));
                    statement.executeUpdate();
                }
                logActivity(connection, "MEMBER_REGISTERED",
                        "Registered member " + name.trim() + " (" + memberId + ")");
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
        return findById(memberId);
    }

    public void update(Member member) throws SQLException {
        if (member == null || member.memberId() == null || member.memberId().isBlank()) {
            throw new IllegalArgumentException("A valid member ID is required.");
        }
        validate(member.name(), member.email(), member.phone());

        String sql = """
                UPDATE members
                SET name = ?, department = ?, email = ?, phone = ?
                WHERE member_id = ?
                """;
        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setString(1, member.name().trim());
                    statement.setString(2, blankToNull(member.department()));
                    statement.setString(3, blankToNull(member.email()));
                    statement.setString(4, blankToNull(member.phone()));
                    statement.setString(5, member.memberId());
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("The selected member no longer exists.");
                    }
                }
                logActivity(connection, "MEMBER_UPDATED",
                        "Updated member " + member.name().trim() + " (" + member.memberId() + ")");
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public void setActive(String memberId, boolean active) throws SQLException {
        if (memberId == null || memberId.isBlank()) {
            throw new IllegalArgumentException("A valid member ID is required.");
        }

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String name;
                try (PreparedStatement find = connection.prepareStatement(
                        "SELECT name, status FROM members WHERE member_id = ?")) {
                    find.setString(1, memberId);
                    try (ResultSet resultSet = find.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new SQLException("The selected member no longer exists.");
                        }
                        name = resultSet.getString("name");
                        String status = resultSet.getString("status");
                        if ((active && "ACTIVE".equals(status))
                                || (!active && "INACTIVE".equals(status))) {
                            throw new IllegalArgumentException(
                                    "Member is already " + status.toLowerCase(Locale.ROOT) + ".");
                        }
                    }
                }

                if (!active && countActiveLoans(connection, memberId) > 0) {
                    throw new IllegalArgumentException(
                            "This member has active loans and cannot be deactivated.");
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "UPDATE members SET status = ? WHERE member_id = ?")) {
                    statement.setString(1, active ? "ACTIVE" : "INACTIVE");
                    statement.setString(2, memberId);
                    statement.executeUpdate();
                }
                logActivity(connection, active ? "MEMBER_ACTIVATED" : "MEMBER_DEACTIVATED",
                        (active ? "Activated member " : "Deactivated member ")
                                + name + " (" + memberId + ")");
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public void delete(String memberId) throws SQLException {
        if (memberId == null || memberId.isBlank()) {
            throw new IllegalArgumentException("A valid member ID is required.");
        }

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String name;
                try (PreparedStatement find = connection.prepareStatement(
                        "SELECT name FROM members WHERE member_id = ?")) {
                    find.setString(1, memberId);
                    try (ResultSet resultSet = find.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new SQLException("The selected member no longer exists.");
                        }
                        name = resultSet.getString("name");
                    }
                }
                if (countAnyLoans(connection, memberId) > 0) {
                    throw new IllegalArgumentException(
                            "This member has borrowing history and cannot be deleted.");
                }
                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM members WHERE member_id = ?")) {
                    statement.setString(1, memberId);
                    statement.executeUpdate();
                }
                logActivity(connection, "MEMBER_DELETED",
                        "Deleted member " + name + " (" + memberId + ")");
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public List<BorrowingHistory> loadBorrowingHistory(String memberId) throws SQLException {
        String sql = """
                SELECT i.transaction_id, b.title, i.issue_date, i.due_date,
                       i.return_date, i.status
                FROM issued_books i
                JOIN books b ON b.book_id = i.book_id
                WHERE i.member_id = ?
                ORDER BY i.issue_date DESC, i.transaction_id DESC
                """;
        List<BorrowingHistory> history = new ArrayList<>();
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, memberId);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    history.add(new BorrowingHistory(
                            resultSet.getString("transaction_id"),
                            resultSet.getString("title"),
                            resultSet.getString("issue_date"),
                            resultSet.getString("due_date"),
                            resultSet.getString("return_date"),
                            resultSet.getString("status")));
                }
            }
        }
        return history;
    }

    private int countActiveLoans(Connection connection, String memberId) throws SQLException {
        return countLoans(connection, memberId, true);
    }

    private int countAnyLoans(Connection connection, String memberId) throws SQLException {
        return countLoans(connection, memberId, false);
    }

    private int countLoans(Connection connection, String memberId, boolean activeOnly)
            throws SQLException {
        String sql = activeOnly
                ? "SELECT COUNT(*) FROM issued_books WHERE member_id = ? AND status IN ('ISSUE', 'OVERDUE')"
                : "SELECT COUNT(*) FROM issued_books WHERE member_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, memberId);
            try (ResultSet resultSet = statement.executeQuery()) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }
    }

    private void logActivity(Connection connection, String type, String description)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO activity_logs(activity_type, description) VALUES (?, ?)")) {
            statement.setString(1, type);
            statement.setString(2, description);
            statement.executeUpdate();
        }
    }

    private static String generateMemberId() {
        return "MEM-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
    }

    private static void validate(String name, String email, String phone) {
        if (name == null || name.isBlank() || name.trim().length() > 120) {
            throw new IllegalArgumentException("Name is required and must be at most 120 characters.");
        }
        if (email != null && !email.isBlank()
                && !email.trim().matches("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$")) {
            throw new IllegalArgumentException("Enter a valid email address.");
        }
        if (phone != null && !phone.isBlank()) {
            String digits = phone.replaceAll("\\D", "");
            if (digits.length() < 7 || digits.length() > 15
                    || !phone.matches("[+0-9() .-]+")) {
                throw new IllegalArgumentException(
                        "Enter a valid phone number (7-15 digits, with optional +, spaces, or separators).");
            }
        }
    }

    private static Member readMember(ResultSet resultSet) throws SQLException {
        return new Member(
                resultSet.getString("member_id"),
                resultSet.getString("name"),
                resultSet.getString("department"),
                resultSet.getString("email"),
                resultSet.getString("phone"),
                resultSet.getString("registration_date"),
                resultSet.getString("status"));
    }

    private static void bindSearch(PreparedStatement statement, String query, String pattern)
            throws SQLException {
        statement.setString(1, query);
        for (int parameter = 2; parameter <= 6; parameter++) {
            statement.setString(parameter, pattern);
        }
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record PageResult(List<Member> members, long totalMembers) {
    }

    public record BorrowingHistory(
            String transactionId,
            String title,
            String issueDate,
            String dueDate,
            String returnDate,
            String status) {
    }
}
