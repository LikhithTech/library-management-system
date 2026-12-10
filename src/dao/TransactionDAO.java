package dao;

import database.DBConnection;
import models.Transaction;
import models.Transaction.ReturnResult;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Creates, searches, and returns issued-book transactions.
 */
public final class TransactionDAO {
    public Transaction issueBook(String memberId, int bookId, int borrowingDays)
            throws SQLException {
        if (memberId == null || memberId.isBlank() || bookId <= 0) {
            throw new IllegalArgumentException("Select a valid member and book.");
        }
        if (borrowingDays < 1 || borrowingDays > 365) {
            throw new IllegalArgumentException("Borrowing period must be between 1 and 365 days.");
        }

        String transactionId = "TXN-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement updateStock = connection.prepareStatement("""
                        UPDATE books
                        SET available_copies = available_copies - 1
                        WHERE book_id = ? AND available_copies > 0
                        """)) {
                    updateStock.setInt(1, bookId);
                    if (updateStock.executeUpdate() != 1) {
                        throw new IllegalArgumentException(
                                "This book is unavailable or has no available copies.");
                    }
                }

                String memberName;
                try (PreparedStatement member = connection.prepareStatement(
                        "SELECT name, status FROM members WHERE member_id = ?")) {
                    member.setString(1, memberId);
                    try (ResultSet resultSet = member.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new IllegalArgumentException("The selected member does not exist.");
                        }
                        if (!"ACTIVE".equals(resultSet.getString("status"))) {
                            throw new IllegalArgumentException(
                                    "Only active members can borrow books.");
                        }
                        memberName = resultSet.getString("name");
                    }
                }

                String bookTitle;
                String isbn;
                try (PreparedStatement book = connection.prepareStatement(
                        "SELECT title, isbn FROM books WHERE book_id = ?")) {
                    book.setInt(1, bookId);
                    try (ResultSet resultSet = book.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new IllegalArgumentException("The selected book does not exist.");
                        }
                        bookTitle = resultSet.getString("title");
                        isbn = resultSet.getString("isbn");
                    }
                }

                try (PreparedStatement duplicate = connection.prepareStatement("""
                        SELECT 1 FROM issued_books
                        WHERE member_id = ? AND book_id = ? AND status IN ('ISSUE', 'OVERDUE')
                        LIMIT 1
                        """)) {
                    duplicate.setString(1, memberId);
                    duplicate.setInt(2, bookId);
                    try (ResultSet resultSet = duplicate.executeQuery()) {
                        if (resultSet.next()) {
                            throw new IllegalArgumentException(
                                    "This member already has an active loan for this book.");
                        }
                    }
                }

                String issueDate;
                String dueDate;
                try (PreparedStatement dates = connection.prepareStatement(
                        "SELECT date('now') AS issue_date, date('now', ?) AS due_date")) {
                    dates.setString(1, "+" + borrowingDays + " days");
                    try (ResultSet resultSet = dates.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new SQLException("Could not calculate issue and due dates.");
                        }
                        issueDate = resultSet.getString("issue_date");
                        dueDate = resultSet.getString("due_date");
                    }
                }

                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO issued_books
                            (transaction_id, book_id, member_id, issue_date, due_date, status)
                        VALUES (?, ?, ?, ?, ?, 'ISSUE')
                        """)) {
                    insert.setString(1, transactionId);
                    insert.setInt(2, bookId);
                    insert.setString(3, memberId);
                    insert.setString(4, issueDate);
                    insert.setString(5, dueDate);
                    insert.executeUpdate();
                }

                try (PreparedStatement activity = connection.prepareStatement("""
                        INSERT INTO activity_logs(activity_type, description)
                        VALUES ('BOOK_ISSUED', ?)
                        """)) {
                    activity.setString(1, "Issued \"" + bookTitle + "\" to "
                            + memberName + " (" + memberId + "); transaction " + transactionId);
                    activity.executeUpdate();
                }

                connection.commit();
                return new Transaction(transactionId, bookId, bookTitle, isbn,
                        memberId, memberName, issueDate, dueDate, "ISSUE");
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                if (exception instanceof SQLException sqlException
                        && sqlException.getMessage() != null
                        && sqlException.getMessage().toLowerCase(Locale.ROOT)
                        .contains("idx_issued_active_member_book")) {
                    throw new IllegalArgumentException(
                            "This member already has an active loan for this book.", exception);
                }
                throw exception;
            }
        }
    }

    public PageResult searchActiveIssues(String query, int page, int pageSize) throws SQLException {
        if (page < 0 || pageSize < 1 || pageSize > 500) {
            throw new IllegalArgumentException("Invalid pagination values.");
        }
        String cleanQuery = query == null ? "" : query.trim();
        String pattern = "%" + escapeLike(cleanQuery) + "%";
        String filter = """
                WHERE i.status IN ('ISSUE', 'OVERDUE')
                  AND (? = ''
                    OR lower(i.transaction_id) LIKE lower(?) ESCAPE '\\'
                    OR lower(i.member_id) LIKE lower(?) ESCAPE '\\'
                    OR lower(m.name) LIKE lower(?) ESCAPE '\\'
                    OR lower(b.title) LIKE lower(?) ESCAPE '\\'
                    OR lower(COALESCE(b.isbn, '')) LIKE lower(?) ESCAPE '\\'
                    OR lower(COALESCE(b.isbn13, '')) LIKE lower(?) ESCAPE '\\')
                """;
        String from = """
                FROM issued_books i
                JOIN members m ON m.member_id = i.member_id
                JOIN books b ON b.book_id = i.book_id
                """;
        String countSql = "SELECT COUNT(*) " + from + filter;
        String pageSql = """
                SELECT i.transaction_id, i.book_id, b.title AS book_title, b.isbn,
                       i.member_id, m.name AS member_name, i.issue_date, i.due_date,
                       CASE WHEN i.due_date < date('now') THEN 'OVERDUE' ELSE i.status END AS status
                """ + from + filter
                + " ORDER BY i.issue_date DESC, i.transaction_id DESC LIMIT ? OFFSET ?";

        try (Connection connection = DBConnection.getConnection()) {
            long total;
            try (PreparedStatement statement = connection.prepareStatement(countSql)) {
                bindSearch(statement, cleanQuery, pattern);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new SQLException("Issued-book count query returned no result.");
                    }
                    total = resultSet.getLong(1);
                }
            }

            List<Transaction> transactions = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(pageSql)) {
                bindSearch(statement, cleanQuery, pattern);
                statement.setInt(8, pageSize);
                statement.setLong(9, (long) page * pageSize);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        transactions.add(readTransaction(resultSet));
                    }
                }
            }
            return new PageResult(transactions, total);
        }
    }

    public Transaction findByTransactionId(String transactionId) throws SQLException {
        String sql = """
                SELECT i.transaction_id, i.book_id, b.title AS book_title, b.isbn,
                       i.member_id, m.name AS member_name, i.issue_date, i.due_date, i.status
                FROM issued_books i
                JOIN members m ON m.member_id = i.member_id
                JOIN books b ON b.book_id = i.book_id
                WHERE i.transaction_id = ?
                """;
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, transactionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("Issued transaction could not be reloaded.");
                }
                return readTransaction(resultSet);
            }
        }
    }

    public ReturnResult previewReturn(String transactionId) throws SQLException {
        try (Connection connection = DBConnection.getConnection()) {
            return loadReturnCalculation(connection, transactionId).result();
        }
    }

    public ReturnResult returnBook(String transactionId) throws SQLException {
        if (transactionId == null || transactionId.isBlank()) {
            throw new IllegalArgumentException("Select an issued transaction to return.");
        }

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ReturnCalculation calculation = loadReturnCalculation(connection, transactionId);
                Transaction transaction = calculation.transaction();

                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE issued_books
                        SET return_date = date('now'), status = 'RETURNED'
                        WHERE transaction_id = ? AND status IN ('ISSUE', 'OVERDUE')
                        """)) {
                    update.setString(1, transactionId);
                    if (update.executeUpdate() != 1) {
                        throw new IllegalArgumentException(
                                "This transaction has already been returned or is no longer active.");
                    }
                }

                try (PreparedStatement updateBook = connection.prepareStatement("""
                        UPDATE books
                        SET available_copies = available_copies + 1
                        WHERE book_id = ? AND available_copies < total_copies
                        """)) {
                    updateBook.setInt(1, transaction.bookId());
                    if (updateBook.executeUpdate() != 1) {
                        throw new SQLException(
                                "Inventory could not be restored without exceeding total copies.");
                    }
                }

                if (calculation.fineAmountCents() > 0) {
                    try (PreparedStatement fine = connection.prepareStatement("""
                            INSERT INTO fines
                                (transaction_id, fine_amount, paid_amount, payment_status,
                                 fine_amount_cents, paid_amount_cents)
                            VALUES (?, ?, 0, 'UNPAID', ?, 0)
                            """)) {
                            fine.setString(1, transactionId);
                            fine.setDouble(2, calculation.fineAmount());
                            fine.setLong(3, calculation.fineAmountCents());
                        fine.executeUpdate();
                    }
                }

                try (PreparedStatement activity = connection.prepareStatement("""
                        INSERT INTO activity_logs(activity_type, description)
                        VALUES ('BOOK_RETURNED', ?)
                        """)) {
                    activity.setString(1, "Returned \"" + transaction.bookTitle()
                            + "\" from " + transaction.memberName() + " ("
                            + transaction.memberId() + "); transaction " + transactionId
                            + "; overdue days " + calculation.overdueDays()
                            + "; fine " + calculation.fineAmount());
                    activity.executeUpdate();
                }

                connection.commit();
                Transaction returned = new Transaction(
                        transaction.transactionId(), transaction.bookId(), transaction.bookTitle(),
                        transaction.isbn(), transaction.memberId(), transaction.memberName(),
                        transaction.issueDate(), transaction.dueDate(), "RETURNED");
                return new ReturnResult(returned, calculation.returnDate(),
                        calculation.overdueDays(), calculation.finePerDay(),
                        calculation.fineAmount());
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public double getFinePerDay() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT setting_value FROM library_settings WHERE setting_key = 'fine_per_day'
                     """);
             ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("Fine-per-day setting is missing.");
            }
            try {
                double amount = Double.parseDouble(resultSet.getString("setting_value"));
                if (!Double.isFinite(amount) || amount < 0) {
                    throw new SQLException("Fine-per-day setting is invalid.");
                }
                return amount;
            } catch (NumberFormatException exception) {
                throw new SQLException("Fine-per-day setting is invalid.", exception);
            }
        }
    }

    public void setFinePerDay(double amount) throws SQLException {
        if (!Double.isFinite(amount) || amount < 0 || amount > 100000) {
            throw new IllegalArgumentException("Fine per day must be between ₹0 and ₹100,000.");
        }
        BigDecimal exactAmount;
        try {
            exactAmount = BigDecimal.valueOf(amount).setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Fine per day must use at most two decimal places.", exception);
        }
        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement setting = connection.prepareStatement("""
                        INSERT INTO library_settings(setting_key, setting_value)
                        VALUES ('fine_per_day', ?)
                        ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
                        """)) {
                    setting.setString(1, exactAmount.toPlainString());
                    setting.executeUpdate();
                }
                try (PreparedStatement activity = connection.prepareStatement("""
                        INSERT INTO activity_logs(activity_type, description)
                        VALUES ('FINE_RATE_UPDATED', ?)
                        """)) {
                    activity.setString(1, "Fine rate set to ₹" + exactAmount.toPlainString()
                            + " per overdue day");
                    activity.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private ReturnCalculation loadReturnCalculation(Connection connection, String transactionId)
            throws SQLException {
        if (transactionId == null || transactionId.isBlank()) {
            throw new IllegalArgumentException("Select an issued transaction to return.");
        }
        String sql = """
                SELECT i.transaction_id, i.book_id, b.title AS book_title, b.isbn,
                       i.member_id, m.name AS member_name, i.issue_date, i.due_date, i.status,
                       date('now') AS return_date,
                       MAX(0, CAST(julianday(date('now')) - julianday(i.due_date) AS INTEGER))
                           AS overdue_days,
                       s.setting_value AS fine_per_day
                FROM issued_books i
                JOIN members m ON m.member_id = i.member_id
                JOIN books b ON b.book_id = i.book_id
                JOIN library_settings s ON s.setting_key = 'fine_per_day'
                WHERE i.transaction_id = ? AND i.status IN ('ISSUE', 'OVERDUE')
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, transactionId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalArgumentException(
                            "Issued transaction was not found or has already been returned.");
                }
                Transaction transaction = readTransaction(resultSet);
                long overdueDays = resultSet.getLong("overdue_days");
                BigDecimal finePerDay;
                long finePerDayCents;
                try {
                    finePerDay = new BigDecimal(resultSet.getString("fine_per_day"))
                            .setScale(2, RoundingMode.UNNECESSARY);
                    finePerDayCents = finePerDay.movePointRight(2).longValueExact();
                } catch (NumberFormatException | ArithmeticException exception) {
                    throw new SQLException("Fine-per-day setting is invalid.", exception);
                }
                long fineAmountCents = Math.multiplyExact(overdueDays, finePerDayCents);
                double fineAmount = BigDecimal.valueOf(fineAmountCents, 2).doubleValue();
                return new ReturnCalculation(transaction, resultSet.getString("return_date"),
                        overdueDays, finePerDay.doubleValue(), fineAmountCents, fineAmount);
            }
        }
    }

    private static Transaction readTransaction(ResultSet resultSet) throws SQLException {
        return new Transaction(
                resultSet.getString("transaction_id"),
                resultSet.getInt("book_id"),
                resultSet.getString("book_title"),
                resultSet.getString("isbn"),
                resultSet.getString("member_id"),
                resultSet.getString("member_name"),
                resultSet.getString("issue_date"),
                resultSet.getString("due_date"),
                resultSet.getString("status"));
    }

    private static void bindSearch(PreparedStatement statement, String query, String pattern)
            throws SQLException {
        statement.setString(1, query);
        for (int parameter = 2; parameter <= 7; parameter++) {
            statement.setString(parameter, pattern);
        }
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private record ReturnCalculation(
            Transaction transaction,
            String returnDate,
            long overdueDays,
            double finePerDay,
            long fineAmountCents,
            double fineAmount) {
        private ReturnResult result() {
            return new ReturnResult(transaction, returnDate, overdueDays, finePerDay, fineAmount);
        }
    }

    public record PageResult(List<Transaction> transactions, long totalTransactions) {
    }
}
