package dao;

import database.DBConnection;
import models.Fine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Queries fine balances and records exact-cent payments with a payment ledger.
 */
public final class FineDAO {
    public PageResult search(String query, String status, int page, int pageSize)
            throws SQLException {
        if (page < 0 || pageSize < 1 || pageSize > 500) {
            throw new IllegalArgumentException("Invalid pagination values.");
        }
        String cleanQuery = query == null ? "" : query.trim();
        String filterStatus = normalizeStatus(status);
        String pattern = "%" + escapeLike(cleanQuery) + "%";
        String filter = """
                WHERE (? = '' OR
                       lower(i.transaction_id) LIKE lower(?) ESCAPE '\\' OR
                       lower(i.member_id) LIKE lower(?) ESCAPE '\\' OR
                       lower(m.name) LIKE lower(?) ESCAPE '\\' OR
                       lower(b.title) LIKE lower(?) ESCAPE '\\')
                  AND (? = '' OR f.payment_status = ?)
                """;
        String joins = """
                FROM fines f
                JOIN issued_books i ON i.transaction_id = f.transaction_id
                JOIN members m ON m.member_id = i.member_id
                JOIN books b ON b.book_id = i.book_id
                """;
        long total;
        List<Fine> fines = new ArrayList<>();
        try (Connection connection = DBConnection.getConnection()) {
            try (PreparedStatement count = connection.prepareStatement(
                    "SELECT COUNT(*) " + joins + filter)) {
                bindSearch(count, cleanQuery, pattern, filterStatus);
                try (ResultSet rs = count.executeQuery()) {
                    if (!rs.next()) {
                        throw new SQLException("Fine count query returned no result.");
                    }
                    total = rs.getLong(1);
                }
            }

            String sql = """
                    SELECT f.fine_id, f.transaction_id, i.member_id, m.name AS member_name,
                           b.title AS book_title,
                           MAX(0, CAST(julianday(i.return_date) - julianday(i.due_date) AS INTEGER))
                               AS overdue_days,
                           f.fine_amount_cents, f.paid_amount_cents,
                           f.fine_amount_cents - f.paid_amount_cents AS outstanding_cents,
                           f.payment_status, f.payment_date
                    """ + joins + filter
                    + " ORDER BY f.fine_id DESC LIMIT ? OFFSET ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bindSearch(statement, cleanQuery, pattern, filterStatus);
                statement.setInt(8, pageSize);
                statement.setLong(9, (long) page * pageSize);
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) {
                        fines.add(readFine(rs));
                    }
                }
            }
        }
        return new PageResult(fines, total);
    }

    public Summary loadSummary() throws SQLException {
        String sql = """
                SELECT COALESCE(SUM(fine_amount_cents), 0) AS total_cents,
                       COALESCE(SUM(paid_amount_cents), 0) AS collected_cents,
                       COALESCE(SUM(fine_amount_cents - paid_amount_cents), 0) AS outstanding_cents
                FROM fines
                """;
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            if (!rs.next()) {
                throw new SQLException("Fine summary query returned no result.");
            }
            return new Summary(money(rs.getLong("total_cents")),
                    money(rs.getLong("collected_cents")),
                    money(rs.getLong("outstanding_cents")));
        }
    }

    public List<Payment> loadPaymentHistory(int fineId) throws SQLException {
        String sql = """
                SELECT payment_reference, amount_cents, payment_date
                FROM fine_payments
                WHERE fine_id = ?
                ORDER BY payment_id DESC
                """;
        List<Payment> payments = new ArrayList<>();
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, fineId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    payments.add(new Payment(rs.getString("payment_reference"),
                            money(rs.getLong("amount_cents")),
                            rs.getString("payment_date")));
                }
            }
        }
        return payments;
    }

    public PaymentResult makePayment(int fineId, BigDecimal amount, String requestKey)
            throws SQLException {
        if (fineId <= 0) {
            throw new IllegalArgumentException("Select a valid fine record.");
        }
        long amountCents = toCents(amount);
        if (amountCents <= 0) {
            throw new IllegalArgumentException("Payment amount must be greater than ₹0.00.");
        }
        if (requestKey == null || requestKey.isBlank()) {
            throw new IllegalArgumentException("A payment request key is required.");
        }

        String paymentReference = "PAY-" + UUID.randomUUID().toString().toUpperCase(Locale.ROOT);
        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                PaymentResult prior = findRequest(connection, requestKey);
                if (prior != null) {
                    ensureSameRequest(prior, fineId, amountCents);
                    connection.rollback();
                    return prior;
                }

                String memberId;
                String transactionId;
                try (PreparedStatement lookup = connection.prepareStatement("""
                        SELECT i.member_id, f.transaction_id
                        FROM fines f JOIN issued_books i ON i.transaction_id = f.transaction_id
                        WHERE f.fine_id = ?
                        """)) {
                    lookup.setInt(1, fineId);
                    try (ResultSet rs = lookup.executeQuery()) {
                        if (!rs.next()) {
                            throw new IllegalArgumentException("Fine record was not found.");
                        }
                        memberId = rs.getString("member_id");
                        transactionId = rs.getString("transaction_id");
                    }
                }

                try (PreparedStatement update = connection.prepareStatement("""
                        UPDATE fines
                        SET paid_amount_cents = paid_amount_cents + ?,
                            paid_amount = (paid_amount_cents + ?) / 100.0,
                            payment_status = CASE
                                WHEN paid_amount_cents + ? = fine_amount_cents THEN 'PAID'
                                ELSE 'PARTIAL'
                            END,
                            payment_date = date('now')
                        WHERE fine_id = ?
                          AND fine_amount_cents - paid_amount_cents >= ?
                        """)) {
                    update.setLong(1, amountCents);
                    update.setLong(2, amountCents);
                    update.setLong(3, amountCents);
                    update.setInt(4, fineId);
                    update.setLong(5, amountCents);
                    if (update.executeUpdate() != 1) {
                        throw new IllegalArgumentException(
                                "Payment exceeds the outstanding fine balance or the fine is already paid.");
                    }
                }

                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO fine_payments
                            (fine_id, payment_reference, request_key, amount_cents, payment_date)
                        VALUES (?, ?, ?, ?, date('now'))
                        """)) {
                    insert.setInt(1, fineId);
                    insert.setString(2, paymentReference);
                    insert.setString(3, requestKey);
                    insert.setLong(4, amountCents);
                    insert.executeUpdate();
                }

                String paymentDate;
                try (PreparedStatement lookup = connection.prepareStatement(
                        "SELECT payment_date FROM fine_payments WHERE payment_reference = ?")) {
                    lookup.setString(1, paymentReference);
                    try (ResultSet rs = lookup.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Recorded payment could not be reloaded.");
                        }
                        paymentDate = rs.getString("payment_date");
                    }
                }

                try (PreparedStatement activity = connection.prepareStatement("""
                        INSERT INTO activity_logs(activity_type, description)
                        VALUES ('FINE_PAYMENT', ?)
                        """)) {
                    activity.setString(1, "Fine payment " + paymentReference + " of "
                            + money(amountCents).toPlainString() + " received for transaction "
                            + transactionId + " from member " + memberId);
                    activity.executeUpdate();
                }

                connection.commit();
                return new PaymentResult(fineId, requestKey, paymentReference,
                        money(amountCents), paymentDate, false);
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                if (exception instanceof SQLException sqlException
                        && sqlException.getMessage() != null
                        && (sqlException.getMessage().contains("fine_payments.request_key")
                        || sqlException.getMessage().contains("fine_payments.payment_reference"))) {
                    return loadCommittedRequest(fineId, amountCents, requestKey);
                }
                throw exception;
            }
        }
    }

    public BigDecimal getFinePerDay() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT setting_value FROM library_settings WHERE setting_key = 'fine_per_day'");
             ResultSet rs = statement.executeQuery()) {
            if (!rs.next()) {
                throw new SQLException("Fine-per-day setting is missing.");
            }
            try {
                return new BigDecimal(rs.getString("setting_value")).setScale(2, RoundingMode.UNNECESSARY);
            } catch (NumberFormatException | ArithmeticException exception) {
                throw new SQLException("Fine-per-day setting is invalid.", exception);
            }
        }
    }

    public void setFinePerDay(BigDecimal amount) throws SQLException {
        long cents = toCents(amount);
        if (cents < 0 || cents > 10_000_000) {
            throw new IllegalArgumentException("Fine per day must be between ₹0.00 and ₹100,000.00.");
        }
        BigDecimal normalized = money(cents);
        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement setting = connection.prepareStatement("""
                        INSERT INTO library_settings(setting_key, setting_value)
                        VALUES ('fine_per_day', ?)
                        ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value
                        """)) {
                    setting.setString(1, normalized.toPlainString());
                    setting.executeUpdate();
                }
                try (PreparedStatement activity = connection.prepareStatement("""
                        INSERT INTO activity_logs(activity_type, description)
                        VALUES ('FINE_RATE_UPDATED', ?)
                        """)) {
                    activity.setString(1, "Fine rate set to ₹" + normalized.toPlainString()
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

    private PaymentResult findRequest(Connection connection, String requestKey) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT fine_id, payment_reference, request_key, amount_cents, payment_date
                FROM fine_payments WHERE request_key = ?
                """)) {
            statement.setString(1, requestKey);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new PaymentResult(rs.getInt("fine_id"), rs.getString("request_key"),
                        rs.getString("payment_reference"), money(rs.getLong("amount_cents")),
                        rs.getString("payment_date"), true);
            }
        }
    }

    private PaymentResult loadCommittedRequest(int fineId, long amountCents, String requestKey)
            throws SQLException {
        try (Connection connection = DBConnection.getConnection()) {
            PaymentResult result = findRequest(connection, requestKey);
            if (result == null) {
                throw new SQLException("Payment request conflicted but no completed payment was found.");
            }
            ensureSameRequest(result, fineId, amountCents);
            return result;
        }
    }

    private static void ensureSameRequest(PaymentResult result, int fineId, long amountCents) {
        if (result.fineId() != fineId || result.amount().compareTo(money(amountCents)) != 0) {
            throw new IllegalArgumentException(
                    "This payment request key was already used for a different payment.");
        }
    }

    private static void bindSearch(PreparedStatement statement, String query, String pattern,
                                   String status) throws SQLException {
        statement.setString(1, query);
        for (int parameter = 2; parameter <= 5; parameter++) {
            statement.setString(parameter, pattern);
        }
        statement.setString(6, status);
        statement.setString(7, status);
    }

    private static Fine readFine(ResultSet rs) throws SQLException {
        return new Fine(rs.getInt("fine_id"), rs.getString("transaction_id"),
                rs.getString("member_id"), rs.getString("member_name"),
                rs.getString("book_title"), rs.getLong("overdue_days"),
                money(rs.getLong("fine_amount_cents")),
                money(rs.getLong("paid_amount_cents")),
                money(rs.getLong("outstanding_cents")),
                displayStatus(rs.getString("payment_status")),
                rs.getString("payment_date"));
    }

    private static String normalizeStatus(String status) {
        if (status == null || status.isBlank() || "ALL".equalsIgnoreCase(status)) {
            return "";
        }
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "PAID" -> "PAID";
            case "UNPAID" -> "UNPAID";
            case "PARTIAL", "PARTIALLY PAID" -> "PARTIAL";
            default -> throw new IllegalArgumentException("Unknown fine payment status.");
        };
    }

    private static String displayStatus(String status) {
        return "PARTIAL".equals(status) ? "PARTIALLY PAID" : status;
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    public static long toCents(BigDecimal amount) {
        if (amount == null || amount.signum() < 0) {
            throw new IllegalArgumentException("Amount must be non-negative.");
        }
        try {
            return amount.setScale(2, RoundingMode.UNNECESSARY)
                    .movePointRight(2).longValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Amount must be a valid currency amount with at most 2 decimals.",
                    exception);
        }
    }

    private static BigDecimal money(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    public record PageResult(List<Fine> fines, long totalFines) {
    }

    public record Summary(BigDecimal totalFines, BigDecimal collectedFines,
                          BigDecimal outstandingFines) {
    }

    public record Payment(String paymentReference, BigDecimal amount, String paymentDate) {
    }

    public record PaymentResult(int fineId, String requestKey, String paymentReference,
                                BigDecimal amount, String paymentDate, boolean duplicateRequest) {
    }
}
