package dao;

import database.DBConnection;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads filtered reports from SQLite without changing operational records.
 */
public final class ReportDAO {
    public List<String> headers(ReportType type) {
        if (type == null) {
            throw new IllegalArgumentException("Select a report type.");
        }
        return definition(type).columns().stream().map(Column::header).toList();
    }

    public PageResult loadPage(ReportFilter filter, int page, int pageSize) throws SQLException {
        validatePage(page, pageSize);
        Query query = buildQuery(filter);
        long total;
        Summary summary;
        try (Connection connection = DBConnection.getConnection()) {
            String countExpression = filter.type() == ReportType.MOST_BORROWED_BOOKS
                    ? "COUNT(DISTINCT b.book_id)" : "COUNT(*)";
            try (PreparedStatement count = connection.prepareStatement(
                    "SELECT " + countExpression + " " + query.fromWhere())) {
                bind(count, filter, query);
                try (ResultSet rs = count.executeQuery()) {
                    if (!rs.next()) {
                        throw new SQLException("Report count query returned no result.");
                    }
                    total = rs.getLong(1);
                }
            }
            summary = loadSummary(connection, filter, query, total);

            List<List<String>> rows = new ArrayList<>();
            String sql = "SELECT " + query.select() + " " + query.fromWhere()
                    + groupBy(filter.type())
                    + " ORDER BY " + query.orderBy() + " LIMIT ? OFFSET ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, filter, query);
                statement.setInt(query.parameterCount() + 1, pageSize);
                statement.setLong(query.parameterCount() + 2, (long) page * pageSize);
                try (ResultSet rs = statement.executeQuery()) {
                    while (rs.next()) {
                        rows.add(readRow(rs, query.columns()));
                    }
                }
            }
            return new PageResult(query.headers(), rows, total, summary);
        }
    }

    public void exportAll(ReportFilter filter, RowConsumer consumer) throws SQLException {
        Query query = buildQuery(filter);
        String sql = "SELECT " + query.select() + " " + query.fromWhere()
                + groupBy(filter.type())
                + " ORDER BY " + query.orderBy();
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, filter, query);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    consumer.accept(readRow(rs, query.columns()));
                }
            }
        }
    }

    public Summary loadSummary(ReportFilter filter) throws SQLException {
        Query query = buildQuery(filter);
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT " + (filter.type() == ReportType.MOST_BORROWED_BOOKS
                             ? "COUNT(DISTINCT b.book_id)" : "COUNT(*)") + " " + query.fromWhere())) {
            bind(statement, filter, query);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Report summary query returned no result.");
                }
                return loadSummary(connection, filter, query, rs.getLong(1));
            }
        }
    }

    private Summary loadSummary(Connection connection, ReportFilter filter, Query query, long total)
            throws SQLException {
        if (query.summaryExpression() == null) {
            return new Summary(total, query.summaryLabel(), "");
        }
        String expression = filter.type() == ReportType.MOST_BORROWED_BOOKS
                ? "COUNT(i.transaction_id)" : "SUM(" + query.summaryExpression() + ")";
        String sql = "SELECT COALESCE(" + expression + ", 0) " + query.fromWhere();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, filter, query);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Report summary total query returned no result.");
                }
                return new Summary(total, query.summaryLabel(),
                        money(rs.getLong(1)).toPlainString());
            }
        }
    }

    private Query buildQuery(ReportFilter filter) {
        if (filter == null || filter.type() == null) {
            throw new IllegalArgumentException("Select a report type.");
        }
        ReportType type = filter.type();
        String search = filter.search() == null ? "" : filter.search().trim();
        String status = filter.status() == null ? "" : filter.status().trim();
        String start = cleanDate(filter.startDate());
        String end = cleanDate(filter.endDate());
        if (!start.isEmpty() && !end.isEmpty() && start.compareTo(end) > 0) {
            throw new IllegalArgumentException("Start date must not be after end date.");
        }

        Definition definition = definition(type);
        String from = definition.from();
        String baseFilter = "";
        int baseMarker = from.indexOf("WHERE_BASE");
        if (baseMarker >= 0) {
            baseFilter = from.substring(baseMarker + "WHERE_BASE".length()).trim();
            from = from.substring(0, baseMarker).trim();
        }
        StringBuilder where = new StringBuilder(" WHERE 1=1 ");
        if (!baseFilter.isEmpty()) {
            where.append(" AND (").append(baseFilter).append(") ");
        }
        int parameterCount = 0;
        if (!search.isEmpty() && definition.searchExpression() != null) {
            where.append(" AND lower(").append(definition.searchExpression())
                    .append(") LIKE lower(?) ESCAPE '\\' ");
            parameterCount++;
        }
        if (!status.isEmpty() && definition.statusExpression() != null) {
            where.append(" AND ").append(definition.statusExpression()).append(" = ? ");
            parameterCount++;
        }
        if (!start.isEmpty() && definition.dateExpression() != null) {
            where.append(" AND ").append(definition.dateExpression()).append(" >= date(?) ");
            parameterCount++;
        }
        if (!end.isEmpty() && definition.dateExpression() != null) {
            where.append(" AND ").append(definition.dateExpression())
                    .append(" < date(?, '+1 day') ");
            parameterCount++;
        }
        return new Query(selectColumns(definition.columns()), from + where,
                definition.orderBy(), definition.columns(), definition.summaryExpression(),
                definition.summaryLabel(), parameterCount, search, status, start, end);
    }

    private void bind(PreparedStatement statement, ReportFilter filter, Query query) throws SQLException {
        int index = 1;
        if (!query.search().isEmpty() && definition(filter.type()).searchExpression() != null) {
            statement.setString(index++, "%" + escapeLike(query.search()) + "%");
        }
        if (!query.status().isEmpty() && definition(filter.type()).statusExpression() != null) {
            statement.setString(index++, query.status().toUpperCase(Locale.ROOT));
        }
        if (!query.startDate().isEmpty() && definition(filter.type()).dateExpression() != null) {
            statement.setString(index++, query.startDate());
        }
        if (!query.endDate().isEmpty() && definition(filter.type()).dateExpression() != null) {
            statement.setString(index, query.endDate());
        }
    }

    private List<String> readRow(ResultSet rs, List<Column> columns) throws SQLException {
        List<String> values = new ArrayList<>(columns.size());
        for (int i = 0; i < columns.size(); i++) {
            Column column = columns.get(i);
            switch (column.kind()) {
                case CENTS -> values.add(money(rs.getLong(i + 1)).toPlainString());
                case LONG -> values.add(Long.toString(rs.getLong(i + 1)));
                case DECIMAL -> {
                    BigDecimal value = rs.getBigDecimal(i + 1);
                    values.add(value == null ? "" : value.stripTrailingZeros().toPlainString());
                }
                case TEXT -> {
                    String value = rs.getString(i + 1);
                    values.add(value == null ? "" : value);
                }
            }
        }
        return values;
    }

    private Definition definition(ReportType type) {
        return switch (type) {
            case BOOK_CATALOGUE -> def(
                    cols(c("Book ID", "b.book_id", Kind.LONG), c("Title", "b.title", Kind.TEXT),
                            c("Authors", "b.authors", Kind.TEXT), c("ISBN", "b.isbn", Kind.TEXT),
                            c("ISBN-13", "b.isbn13", Kind.TEXT), c("Publisher", "b.publisher", Kind.TEXT),
                            c("Publication date", "b.publication_date", Kind.TEXT),
                            c("Language", "b.language_code", Kind.TEXT),
                            c("Total copies", "b.total_copies", Kind.LONG),
                            c("Available copies", "b.available_copies", Kind.LONG)),
                    "FROM books b", "b.title, b.book_id", "b.title", null, null, "Book titles");
            case AVAILABLE_BOOKS -> def(
                    cols(c("Book ID", "b.book_id", Kind.LONG), c("Title", "b.title", Kind.TEXT),
                            c("Authors", "b.authors", Kind.TEXT), c("ISBN", "b.isbn", Kind.TEXT),
                            c("ISBN-13", "b.isbn13", Kind.TEXT), c("Publisher", "b.publisher", Kind.TEXT),
                            c("Total copies", "b.total_copies", Kind.LONG),
                            c("Available copies", "b.available_copies", Kind.LONG)),
                    "FROM books b WHERE_BASE b.available_copies > 0", "b.title, b.book_id",
                    "b.title", null, null, "Available titles");
            case CURRENTLY_ISSUED -> loanDefinition(
                    "i.status IN ('ISSUE','OVERDUE')", "i.issue_date", "i.status", "i.issue_date DESC");
            case RETURNED_BOOKS -> loanDefinition("i.status = 'RETURNED'", "i.return_date",
                    "i.status", "i.return_date DESC, i.transaction_id");
            case OVERDUE_BOOKS -> loanDefinition(
                    "i.status IN ('ISSUE','OVERDUE') AND i.due_date < date('now')",
                    "i.due_date", "i.status", "i.due_date, i.transaction_id");
            case REGISTERED_MEMBERS -> memberDefinition("", "m.registration_date",
                    "m.status", "m.registration_date DESC, m.member_id");
            case ACTIVE_INACTIVE_MEMBERS -> memberDefinition("", "m.registration_date",
                    "m.status", "m.name, m.member_id");
            case MEMBER_BORROWING_HISTORY -> loanDefinition("", "i.issue_date", "i.status",
                    "i.issue_date DESC, i.transaction_id");
            case FINE_COLLECTION -> fineDefinition("f.fine_amount_cents > 0",
                    "i.return_date", "f.payment_status", "f.fine_id DESC",
                    "f.paid_amount_cents", "Collected fine payments (₹)");
            case OUTSTANDING_FINES -> fineDefinition(
                    "f.fine_amount_cents > f.paid_amount_cents", "i.return_date",
                    "f.payment_status", "f.fine_id DESC",
                    "(f.fine_amount_cents - f.paid_amount_cents)", "Outstanding balance (₹)");
            case PAYMENT_HISTORY -> paymentDefinition();
            case MOST_BORROWED_BOOKS -> mostBorrowedDefinition();
            case LIBRARY_ACTIVITY -> activityDefinition();
        };
    }

    private Definition loanDefinition(String base, String date, String status, String order) {
        String baseWhere = base.isEmpty() ? "" : "WHERE_BASE " + base;
        return def(cols(c("Transaction ID", "i.transaction_id", Kind.TEXT),
                        c("Member ID", "i.member_id", Kind.TEXT), c("Member name", "m.name", Kind.TEXT),
                        c("Book ID", "b.book_id", Kind.LONG), c("Book title", "b.title", Kind.TEXT),
                        c("ISBN", "b.isbn", Kind.TEXT), c("ISBN-13", "b.isbn13", Kind.TEXT),
                        c("Issue date", "i.issue_date", Kind.TEXT), c("Due date", "i.due_date", Kind.TEXT),
                        c("Return date", "i.return_date", Kind.TEXT), c("Status", "i.status", Kind.TEXT)),
                "FROM issued_books i JOIN members m ON m.member_id=i.member_id "
                        + "JOIN books b ON b.book_id=i.book_id " + baseWhere,
                order, "b.title || ' ' || m.name || ' ' || i.member_id || ' ' || i.transaction_id",
                status, date, "Records");
    }

    private Definition memberDefinition(String base, String date, String status, String order) {
        String baseWhere = base.isEmpty() ? "" : "WHERE_BASE " + base;
        return def(cols(c("Member ID", "m.member_id", Kind.TEXT), c("Name", "m.name", Kind.TEXT),
                        c("Department", "m.department", Kind.TEXT), c("Email", "m.email", Kind.TEXT),
                        c("Phone", "m.phone", Kind.TEXT), c("Registration date", "m.registration_date", Kind.TEXT),
                        c("Status", "m.status", Kind.TEXT)),
                "FROM members m " + baseWhere, order,
                "m.name || ' ' || m.member_id || ' ' || COALESCE(m.email,'') || ' ' || COALESCE(m.phone,'')",
                status, date, "Members");
    }

    private Definition fineDefinition(String base, String date, String status, String order,
                                     String summary, String summaryLabel) {
        return def(cols(c("Fine ID", "f.fine_id", Kind.LONG),
                        c("Transaction ID", "f.transaction_id", Kind.TEXT),
                        c("Member ID", "i.member_id", Kind.TEXT), c("Member name", "m.name", Kind.TEXT),
                        c("Book title", "b.title", Kind.TEXT),
                        c("Overdue days", "MAX(0, CAST(julianday(i.return_date)-julianday(i.due_date) AS INTEGER))", Kind.LONG),
                        c("Total fine (₹)", "f.fine_amount_cents", Kind.CENTS),
                        c("Paid amount (₹)", "f.paid_amount_cents", Kind.CENTS),
                        c("Outstanding (₹)", "(f.fine_amount_cents-f.paid_amount_cents)", Kind.CENTS),
                        c("Payment status", "f.payment_status", Kind.TEXT),
                        c("Payment date", "f.payment_date", Kind.TEXT)),
                "FROM fines f JOIN issued_books i ON i.transaction_id=f.transaction_id "
                        + "JOIN members m ON m.member_id=i.member_id JOIN books b ON b.book_id=i.book_id "
                        + "WHERE_BASE " + base,
                order, "i.member_id || ' ' || m.name || ' ' || i.transaction_id || ' ' || b.title",
                status, date, summaryLabel, summary);
    }

    private Definition paymentDefinition() {
        return def(cols(c("Payment ID", "p.payment_id", Kind.LONG),
                        c("Payment reference", "p.payment_reference", Kind.TEXT),
                        c("Transaction ID", "f.transaction_id", Kind.TEXT),
                        c("Member ID", "i.member_id", Kind.TEXT), c("Member name", "m.name", Kind.TEXT),
                        c("Book title", "b.title", Kind.TEXT),
                        c("Amount (₹)", "p.amount_cents", Kind.CENTS),
                        c("Payment date", "p.payment_date", Kind.TEXT)),
                "FROM fine_payments p JOIN fines f ON f.fine_id=p.fine_id "
                        + "JOIN issued_books i ON i.transaction_id=f.transaction_id "
                        + "JOIN members m ON m.member_id=i.member_id JOIN books b ON b.book_id=i.book_id",
                "p.payment_id DESC",
                "p.payment_reference || ' ' || f.transaction_id || ' ' || i.member_id || ' ' || m.name || ' ' || b.title",
                null, "p.payment_date", "Amount collected (₹)", "p.amount_cents");
    }

    private Definition mostBorrowedDefinition() {
        return def(cols(c("Book ID", "b.book_id", Kind.LONG), c("Title", "b.title", Kind.TEXT),
                        c("Authors", "b.authors", Kind.TEXT), c("ISBN", "b.isbn", Kind.TEXT),
                        c("ISBN-13", "b.isbn13", Kind.TEXT),
                        c("Borrow count", "COUNT(i.transaction_id)", Kind.LONG)),
                "FROM books b LEFT JOIN issued_books i ON i.book_id=b.book_id",
                "COUNT(i.transaction_id) DESC, b.title, b.book_id", "b.title || ' ' || COALESCE(b.authors,'')",
                null, "i.issue_date", "Borrow transactions");
    }

    private Definition activityDefinition() {
        return def(cols(c("Log ID", "a.log_id", Kind.LONG), c("Activity type", "a.activity_type", Kind.TEXT),
                        c("Description", "a.description", Kind.TEXT), c("Date and time", "a.created_at", Kind.TEXT)),
                "FROM activity_logs a", "a.log_id DESC", "a.activity_type || ' ' || a.description",
                "a.activity_type", "a.created_at", "Activities");
    }

    private String selectColumns(List<Column> columns) {
        List<String> expressions = new ArrayList<>(columns.size());
        for (Column column : columns) {
            expressions.add(column.expression());
        }
        return String.join(", ", expressions);
    }

    private String groupBy(ReportType type) {
        return type == ReportType.MOST_BORROWED_BOOKS ? " GROUP BY b.book_id " : "";
    }

    private Definition def(List<Column> columns, String from, String orderBy,
                           String search, String status, String date, String summaryLabel) {
        return def(columns, from, orderBy, search, status, date, summaryLabel, null);
    }

    private Definition def(List<Column> columns, String from, String orderBy,
                           String search, String status, String date,
                           String summaryLabel, String summaryExpression) {
        return new Definition(columns, from, orderBy, search, status, date,
                summaryLabel, summaryExpression);
    }

    private List<Column> cols(Column... columns) {
        return List.of(columns);
    }

    private Column c(String header, String expression, Kind kind) {
        return new Column(header, expression, kind);
    }

    private void validatePage(int page, int pageSize) {
        if (page < 0 || pageSize < 1 || pageSize > 500) {
            throw new IllegalArgumentException("Invalid report pagination values.");
        }
    }

    private String cleanDate(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        try {
            return java.time.LocalDate.parse(value.trim()).toString();
        } catch (java.time.format.DateTimeParseException exception) {
            throw new IllegalArgumentException("Dates must use YYYY-MM-DD format.", exception);
        }
    }

    private String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private BigDecimal money(long cents) {
        return BigDecimal.valueOf(cents, 2);
    }

    public enum ReportType {
        BOOK_CATALOGUE("Complete book catalogue"),
        AVAILABLE_BOOKS("Available books"),
        CURRENTLY_ISSUED("Currently issued books"),
        RETURNED_BOOKS("Returned books"),
        OVERDUE_BOOKS("Overdue books"),
        REGISTERED_MEMBERS("Registered members"),
        ACTIVE_INACTIVE_MEMBERS("Active and inactive members"),
        MEMBER_BORROWING_HISTORY("Member borrowing history"),
        FINE_COLLECTION("Fine collection"),
        OUTSTANDING_FINES("Outstanding fines"),
        PAYMENT_HISTORY("Payment history"),
        MOST_BORROWED_BOOKS("Most borrowed books"),
        LIBRARY_ACTIVITY("Library activity");

        private final String label;

        ReportType(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Kind {
        TEXT, LONG, DECIMAL, CENTS
    }

    public record ReportFilter(ReportType type, String search, String status,
                               String startDate, String endDate) {
    }

    public record PageResult(List<String> headers, List<List<String>> rows,
                             long totalRecords, Summary summary) {
    }

    public record Summary(long totalRecords, String metricLabel, String metricValue) {
    }

    public interface RowConsumer {
        void accept(List<String> row) throws SQLException;
    }

    private record Column(String header, String expression, Kind kind) {
    }

    private record Definition(List<Column> columns, String from, String orderBy,
                              String searchExpression, String statusExpression,
                              String dateExpression, String summaryLabel,
                              String summaryExpression) {
    }

    private record Query(String select, String fromWhere, String orderBy,
                         List<Column> columns, String summaryExpression, String summaryLabel,
                         int parameterCount, String search, String status, String startDate,
                         String endDate) {
        private List<String> headers() {
            return columns.stream().map(Column::header).toList();
        }
    }
}
