package dao;

import database.DBConnection;
import models.Book;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Database operations for catalogue search and book inventory management.
 */
public final class BookDAO {
    private static final String COLUMNS = """
            book_id, title, authors, isbn, isbn13, publisher, publication_date,
            language_code, average_rating, num_pages, total_copies, available_copies
            """;

    public PageResult search(String query, int page, int pageSize) throws SQLException {
        if (page < 0 || pageSize < 1 || pageSize > 500) {
            throw new IllegalArgumentException("Invalid pagination values.");
        }

        String cleanQuery = query == null ? "" : query.trim();
        String pattern = "%" + escapeLike(cleanQuery) + "%";
        String filter = """
                WHERE ? = ''
                   OR lower(title) LIKE lower(?) ESCAPE '\\'
                   OR lower(COALESCE(authors, '')) LIKE lower(?) ESCAPE '\\'
                   OR lower(COALESCE(isbn, '')) LIKE lower(?) ESCAPE '\\'
                   OR lower(COALESCE(isbn13, '')) LIKE lower(?) ESCAPE '\\'
                   OR lower(COALESCE(publisher, '')) LIKE lower(?) ESCAPE '\\'
                """;

        String countSql = "SELECT COUNT(*) FROM books " + filter;
        String pageSql = "SELECT " + COLUMNS + " FROM books " + filter
                + " ORDER BY title COLLATE NOCASE, book_id LIMIT ? OFFSET ?";
        try (Connection connection = DBConnection.getConnection()) {
            long total;
            try (PreparedStatement countStatement = connection.prepareStatement(countSql)) {
                bindSearch(countStatement, cleanQuery, pattern);
                try (ResultSet resultSet = countStatement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new SQLException("Book count query returned no result.");
                    }
                    total = resultSet.getLong(1);
                }
            }

            List<Book> books = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement(pageSql)) {
                bindSearch(statement, cleanQuery, pattern);
                statement.setInt(7, pageSize);
                statement.setLong(8, (long) page * pageSize);
                try (ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        books.add(readBook(resultSet));
                    }
                }
            }
            return new PageResult(books, total);
        }
    }

    public Book findById(int bookId) throws SQLException {
        String sql = "SELECT " + COLUMNS + " FROM books WHERE book_id = ?";
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, bookId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? readBook(resultSet) : null;
            }
        }
    }

    public void add(Book book) throws SQLException {
        validate(book);
        String sql = """
                INSERT INTO books
                    (title, authors, isbn, isbn13, publisher, publication_date,
                     language_code, average_rating, num_pages, total_copies, available_copies)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ensureNoDuplicate(connection, book, 0);
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    bindBook(statement, book, 1);
                    statement.setInt(10, book.totalCopies());
                    statement.setInt(11, book.totalCopies());
                    statement.executeUpdate();
                }
                logActivity(connection, "BOOK_ADDED",
                        "Added book: " + book.title());
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public void update(Book book) throws SQLException {
        if (book.bookId() <= 0) {
            throw new IllegalArgumentException("Invalid book ID.");
        }
        validate(book);

        String sql = """
                UPDATE books
                SET title = ?, authors = ?, isbn = ?, isbn13 = ?, publisher = ?,
                    publication_date = ?, language_code = ?, average_rating = ?,
                    num_pages = ?, total_copies = ?, available_copies = ?
                WHERE book_id = ?
                """;

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                ensureNoDuplicate(connection, book, book.bookId());
                int activeIssues = countActiveIssues(connection, book.bookId());
                if (book.totalCopies() < activeIssues) {
                    throw new IllegalArgumentException(
                            "Total copies cannot be less than the copies currently issued ("
                                    + activeIssues + ").");
                }

                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    bindBook(statement, book, 1);
                    statement.setInt(10, book.totalCopies());
                    statement.setInt(11, book.totalCopies() - activeIssues);
                    statement.setInt(12, book.bookId());
                    if (statement.executeUpdate() != 1) {
                        throw new SQLException("The selected book no longer exists.");
                    }
                }
                logActivity(connection, "BOOK_UPDATED",
                        "Updated book: " + book.title() + " (ID " + book.bookId() + ")");
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public void delete(int bookId) throws SQLException {
        if (bookId <= 0) {
            throw new IllegalArgumentException("Invalid book ID.");
        }

        try (Connection connection = DBConnection.getConnection()) {
            connection.setAutoCommit(false);
            try {
                String title;
                try (PreparedStatement find = connection.prepareStatement(
                        "SELECT title FROM books WHERE book_id = ?")) {
                    find.setInt(1, bookId);
                    try (ResultSet resultSet = find.executeQuery()) {
                        if (!resultSet.next()) {
                            throw new SQLException("The selected book no longer exists.");
                        }
                        title = resultSet.getString("title");
                    }
                }

                try (PreparedStatement statement = connection.prepareStatement(
                        "DELETE FROM books WHERE book_id = ?")) {
                    statement.setInt(1, bookId);
                    statement.executeUpdate();
                }
                logActivity(connection, "BOOK_DELETED",
                        "Deleted book: " + title + " (ID " + bookId + ")");
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                if (exception.getMessage() != null
                        && exception.getMessage().toLowerCase().contains("foreign key")) {
                    throw new SQLException(
                            "This book has borrowing history and cannot be deleted.", exception);
                }
                throw exception;
            } catch (RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private void ensureNoDuplicate(Connection connection, Book book, int exceptBookId)
            throws SQLException {
        String sql = """
                SELECT book_id FROM books
                WHERE book_id <> ?
                  AND (
                    (? <> '' AND isbn = ?)
                    OR (? <> '' AND isbn13 = ?)
                    OR ((? = '' AND ? = '')
                        AND lower(title) = lower(?)
                        AND lower(COALESCE(authors, '')) = lower(?))
                  )
                LIMIT 1
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, exceptBookId);
            statement.setString(2, book.isbn());
            statement.setString(3, book.isbn());
            statement.setString(4, book.isbn13());
            statement.setString(5, book.isbn13());
            statement.setString(6, book.isbn());
            statement.setString(7, book.isbn13());
            statement.setString(8, book.title());
            statement.setString(9, book.authors() == null ? "" : book.authors());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    throw new IllegalArgumentException(
                            "A book with this ISBN or matching title and author already exists.");
                }
            }
        }
    }

    private int countActiveIssues(Connection connection, int bookId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM issued_books WHERE book_id = ? AND status IN ('ISSUE', 'OVERDUE')")) {
            statement.setInt(1, bookId);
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

    private static void bindSearch(PreparedStatement statement, String query, String pattern)
            throws SQLException {
        statement.setString(1, query);
        for (int parameter = 2; parameter <= 5; parameter++) {
            statement.setString(parameter, pattern);
        }
        statement.setString(6, pattern);
    }

    private static void bindBook(PreparedStatement statement, Book book, int start)
            throws SQLException {
        statement.setString(start, book.title());
        statement.setString(start + 1, book.authors());
        statement.setString(start + 2, emptyToNull(book.isbn()));
        statement.setString(start + 3, emptyToNull(book.isbn13()));
        statement.setString(start + 4, book.publisher());
        statement.setString(start + 5, book.publicationDate());
        statement.setString(start + 6, book.languageCode());
        if (book.averageRating() == null) {
            statement.setNull(start + 7, java.sql.Types.REAL);
        } else {
            statement.setDouble(start + 7, book.averageRating());
        }
        if (book.numPages() == null) {
            statement.setNull(start + 8, java.sql.Types.INTEGER);
        } else {
            statement.setInt(start + 8, book.numPages());
        }
    }

    private static Book readBook(ResultSet resultSet) throws SQLException {
        double rating = resultSet.getDouble("average_rating");
        Double averageRating = resultSet.wasNull() ? null : rating;
        int pages = resultSet.getInt("num_pages");
        Integer numPages = resultSet.wasNull() ? null : pages;
        return new Book(
                resultSet.getInt("book_id"),
                resultSet.getString("title"),
                resultSet.getString("authors"),
                resultSet.getString("isbn"),
                resultSet.getString("isbn13"),
                resultSet.getString("publisher"),
                resultSet.getString("publication_date"),
                resultSet.getString("language_code"),
                averageRating,
                numPages,
                resultSet.getInt("total_copies"),
                resultSet.getInt("available_copies"));
    }

    private static void validate(Book book) {
        if (book == null || book.title() == null || book.title().isBlank()) {
            throw new IllegalArgumentException("Book title is required.");
        }
        if (book.totalCopies() < 0) {
            throw new IllegalArgumentException("Total copies cannot be negative.");
        }
        if (book.averageRating() != null
                && (book.averageRating() < 0 || book.averageRating() > 5)) {
            throw new IllegalArgumentException("Average rating must be between 0 and 5.");
        }
        if (book.numPages() != null && book.numPages() < 0) {
            throw new IllegalArgumentException("Page count cannot be negative.");
        }
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    public record PageResult(List<Book> books, long totalBooks) {
    }
}
