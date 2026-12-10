package database;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Creates the required database tables and indexes when the application starts.
 */
public final class DatabaseInitializer {
    private DatabaseInitializer() {
    }

    public static void initialize() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             Statement statement = connection.createStatement()) {

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS admin (
                        admin_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        username TEXT NOT NULL UNIQUE,
                        password_hash TEXT NOT NULL,
                        created_at TEXT NOT NULL DEFAULT (datetime('now'))
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS books (
                        book_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        title TEXT NOT NULL,
                        authors TEXT,
                        isbn TEXT,
                        isbn13 TEXT,
                        publisher TEXT,
                        publication_date TEXT,
                        language_code TEXT,
                        average_rating REAL,
                        num_pages INTEGER CHECK (num_pages >= 0),
                        total_copies INTEGER NOT NULL DEFAULT 0
                            CHECK (total_copies >= 0),
                        available_copies INTEGER NOT NULL DEFAULT 0
                            CHECK (available_copies >= 0),
                        CHECK (available_copies <= total_copies)
                    )
                    """);

            if (!columnExists(connection, "books", "num_pages")) {
                statement.execute("ALTER TABLE books ADD COLUMN num_pages INTEGER CHECK (num_pages >= 0)");
            }

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS members (
                        member_id TEXT PRIMARY KEY,
                        name TEXT NOT NULL,
                        department TEXT,
                        email TEXT,
                        phone TEXT,
                        registration_date TEXT NOT NULL
                            DEFAULT (date('now')),
                        status TEXT NOT NULL DEFAULT 'ACTIVE'
                            CHECK (status IN ('ACTIVE', 'INACTIVE'))
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS issued_books (
                        transaction_id TEXT PRIMARY KEY,
                        book_id INTEGER NOT NULL,
                        member_id TEXT NOT NULL,
                        issue_date TEXT NOT NULL,
                        due_date TEXT NOT NULL,
                        return_date TEXT,
                        status TEXT NOT NULL DEFAULT 'ISSUE'
                            CHECK (status IN ('ISSUE', 'OVERDUE', 'RETURNED')),
                        FOREIGN KEY (book_id) REFERENCES books(book_id)
                            ON UPDATE CASCADE ON DELETE RESTRICT,
                        FOREIGN KEY (member_id) REFERENCES members(member_id)
                            ON UPDATE CASCADE ON DELETE RESTRICT
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS fines (
                        fine_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        transaction_id TEXT NOT NULL UNIQUE,
                        fine_amount REAL NOT NULL DEFAULT 0
                            CHECK (fine_amount >= 0),
                        paid_amount REAL NOT NULL DEFAULT 0
                            CHECK (paid_amount >= 0),
                        payment_status TEXT NOT NULL DEFAULT 'UNPAID'
                            CHECK (payment_status IN ('UNPAID', 'PARTIAL', 'PAID')),
                        payment_date TEXT,
                        FOREIGN KEY (transaction_id) REFERENCES issued_books(transaction_id)
                            ON UPDATE CASCADE ON DELETE RESTRICT,
                        CHECK (paid_amount <= fine_amount)
                    )
                    """);

            if (!columnExists(connection, "fines", "fine_amount_cents")) {
                statement.execute("ALTER TABLE fines ADD COLUMN fine_amount_cents INTEGER NOT NULL DEFAULT 0 CHECK (fine_amount_cents >= 0)");
            }
            if (!columnExists(connection, "fines", "paid_amount_cents")) {
                statement.execute("ALTER TABLE fines ADD COLUMN paid_amount_cents INTEGER NOT NULL DEFAULT 0 CHECK (paid_amount_cents >= 0)");
            }
            statement.execute("""
                    UPDATE fines
                    SET fine_amount_cents = CAST(ROUND(fine_amount * 100) AS INTEGER)
                    WHERE fine_amount_cents = 0 AND fine_amount > 0
                    """);
            statement.execute("""
                    UPDATE fines
                    SET paid_amount_cents = CAST(ROUND(paid_amount * 100) AS INTEGER)
                    WHERE paid_amount_cents = 0 AND paid_amount > 0
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS fine_payments (
                        payment_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        fine_id INTEGER NOT NULL,
                        payment_reference TEXT NOT NULL UNIQUE,
                        request_key TEXT NOT NULL UNIQUE,
                        amount_cents INTEGER NOT NULL CHECK (amount_cents > 0),
                        payment_date TEXT NOT NULL DEFAULT (date('now')),
                        FOREIGN KEY (fine_id) REFERENCES fines(fine_id) ON DELETE RESTRICT
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS activity_logs (
                        log_id INTEGER PRIMARY KEY AUTOINCREMENT,
                        activity_type TEXT NOT NULL,
                        description TEXT NOT NULL,
                        created_at TEXT NOT NULL DEFAULT (datetime('now'))
                    )
                    """);

            statement.execute("""
                    CREATE TABLE IF NOT EXISTS library_settings (
                        setting_key TEXT PRIMARY KEY,
                        setting_value TEXT NOT NULL
                    )
                    """);
            statement.execute("""
                    INSERT OR IGNORE INTO library_settings(setting_key, setting_value)
                    VALUES ('borrowing_period_days', '14')
                    """);
            statement.execute("""
                    INSERT OR IGNORE INTO library_settings(setting_key, setting_value)
                    VALUES ('fine_per_day', '5')
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_fines_payment_status ON fines(payment_status)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_fine_payments_fine ON fine_payments(fine_id)");

            statement.execute("CREATE INDEX IF NOT EXISTS idx_books_title ON books(title)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_books_authors ON books(authors)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_books_isbn ON books(isbn)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_books_isbn13 ON books(isbn13)");
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_books_unique_isbn ON books(isbn) WHERE isbn IS NOT NULL AND isbn <> ''");
            statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS idx_books_unique_isbn13 ON books(isbn13) WHERE isbn13 IS NOT NULL AND isbn13 <> ''");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_books_publisher ON books(publisher)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_members_name ON members(name)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_members_department ON members(department)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_members_status_name ON members(status, name)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_members_registration ON members(registration_date)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_issued_book ON issued_books(book_id)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_issued_member ON issued_books(member_id)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_issued_status ON issued_books(status)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_issued_issue_date ON issued_books(issue_date)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_issued_return_date ON issued_books(return_date)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_issued_due_date ON issued_books(due_date)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_fines_payment_date ON fines(payment_date)");
            statement.execute("CREATE INDEX IF NOT EXISTS idx_fine_payments_date ON fine_payments(payment_date)");
            statement.execute("""
                    CREATE UNIQUE INDEX IF NOT EXISTS idx_issued_active_member_book
                    ON issued_books(member_id, book_id)
                    WHERE status IN ('ISSUE', 'OVERDUE')
                    """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_activity_created ON activity_logs(created_at)");
        }
    }

    private static boolean columnExists(Connection connection, String tableName, String columnName)
            throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (resultSet.next()) {
                if (columnName.equalsIgnoreCase(resultSet.getString("name"))) {
                    return true;
                }
            }
        }
        return false;
    }
}
