import dao.AdminDAO;
import dao.BookDAO;
import dao.DashboardDAO;
import dao.FineDAO;
import dao.MemberDAO;
import dao.ReportDAO;
import dao.ReportDAO.PageResult;
import dao.ReportDAO.ReportFilter;
import dao.ReportDAO.ReportType;
import database.DBConnection;
import database.DatabaseInitializer;
import database.DatasetImporter;
import models.Book;
import models.Member;
import models.Transaction;
import services.CSVExporter;
import services.FineService;
import services.LibraryService;
import services.ReportService;
import utils.CsvParser;
import utils.PasswordUtils;

import java.io.BufferedReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Repeatable end-to-end checks that only modify disposable SQLite databases.
 */
public final class Phase11IntegrationTest {
    private static String testAdminUsername;
    private static String testAdminPassword;

    private Phase11IntegrationTest() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException(
                    "Usage: Phase11IntegrationTest <baseline-db> <books.csv> <expected-imported-count>");
        }
        Path baselineDatabase = Path.of(args[0]).toAbsolutePath().normalize();
        Path dataset = Path.of(args[1]).toAbsolutePath().normalize();
        int expectedImportedCount = Integer.parseInt(args[2]);
        if (!Files.isRegularFile(baselineDatabase) || !Files.isRegularFile(dataset)
                || expectedImportedCount < 0) {
            throw new IllegalArgumentException("The baseline database and catalogue CSV must exist.");
        }

        initializeEmptyBaseline(baselineDatabase, dataset, expectedImportedCount);
        Snapshot before = snapshot(baselineDatabase);
        Path temporaryDirectory = Files.createTempDirectory("library-phase11-tests-");
        try {
            testDatasetImport(temporaryDirectory.resolve("fresh-import.db"), dataset,
                    expectedImportedCount);
            Path workflowDatabase = temporaryDirectory.resolve("workflow.db");
            Files.copy(baselineDatabase, workflowDatabase);
            System.setProperty("library.db.path", workflowDatabase.toString());
            testConnectionFailure(temporaryDirectory, workflowDatabase);
            testFullWorkflow(workflowDatabase, expectedImportedCount);
            Snapshot after = snapshot(baselineDatabase);
            require(before.equals(after), "The original database changed during tests.");
            System.out.println("PASS: baseline database fingerprint and operational counts unchanged");
            System.out.println("PASS: dataset import and idempotent re-import ("
                    + expectedImportedCount + " titles)");
            System.out.println("PASS: database initialization, admin hashing/login, dashboard, catalogue/member operations");
            System.out.println("PASS: issue/return inventory, fines/payments, reports, CSV export and restart persistence");
            System.out.println("PASS: constraints, rollback, duplicate handling, and FK integrity");
        } finally {
            System.clearProperty("library.db.path");
            deleteTree(temporaryDirectory);
        }
    }

    private static void initializeEmptyBaseline(Path database, Path dataset,
                                                int expectedImportedCount) throws Exception {
        if (Files.size(database) != 0) {
            return;
        }
        System.setProperty("library.db.path", database.toString());
        try {
            DatabaseInitializer.initialize();
            DatasetImporter.ImportResult result = DatasetImporter.importBooks(dataset);
            require(result.imported() == expectedImportedCount,
                    "Could not prepare the disposable baseline: " + result);
        } finally {
            System.clearProperty("library.db.path");
        }
    }

    private static void testDatasetImport(Path freshDatabase, Path dataset,
                                          int expectedImportedCount) throws Exception {
        System.setProperty("library.db.path", freshDatabase.toString());
        DatabaseInitializer.initialize();
        DatasetImporter.ImportResult first = DatasetImporter.importBooks(dataset);
        int dataRows = countDatasetRows(dataset);
        require(first.imported() == expectedImportedCount
                        && first.imported() + first.skipped() == dataRows,
                "Unexpected first catalogue import counts: " + first);
        DatasetImporter.ImportResult second = DatasetImporter.importBooks(dataset);
        require(second.imported() == 0 && second.skipped() == dataRows,
                "Catalogue import is not idempotent: " + second);
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT COUNT(*) AS books, COUNT(DISTINCT isbn13) AS unique_isbns,
                            MIN(title) AS first_title, MAX(book_id) AS last_book_id
                     FROM books
                     """);
             ResultSet resultSet = statement.executeQuery()) {
            require(resultSet.next() && resultSet.getLong("books") == expectedImportedCount,
                    "Imported catalogue has an unexpected number of books.");
            require(resultSet.getLong("unique_isbns") == expectedImportedCount,
                    "Imported catalogue contains duplicate ISBN-13 values.");
            require(resultSet.getString("first_title") != null
                            && resultSet.getInt("last_book_id") > 0,
                    "Catalogue content verification failed.");
        }
        boolean missingDatasetRejected = false;
        try {
            DatasetImporter.importBooks(freshDatabase.resolveSibling("missing-books.csv"));
        } catch (java.io.IOException expected) {
            missingDatasetRejected = true;
        }
        require(missingDatasetRejected, "Missing dataset should return a clear file error.");
    }

    private static int countDatasetRows(Path dataset) throws Exception {
        try (BufferedReader reader = Files.newBufferedReader(dataset, StandardCharsets.UTF_8)) {
            return Math.max(0, CsvParser.parse(reader).size() - 1);
        }
    }

    private static void testFullWorkflow(Path workflowDatabase, int expectedCatalogueCount)
            throws Exception {
        DatabaseInitializer.initialize();
        new LibraryService().setBorrowingPeriodDays(14);
        new FineService().setFinePerDayAmount(new BigDecimal("5.00"));
        assertSchemaTables();
        testAuthentication();
        testCatalogueAndMemberOperations(expectedCatalogueCount);

        MemberDAO memberDAO = new MemberDAO();
        Member member = memberDAO.create("End-to-end, Member", "Testing",
                "phase11@example.test", "+1 555 0100");
        BookDAO bookDAO = new BookDAO();
        Book book = new Book(0, "=HYPERLINK(\"https://example.invalid\",\"End-to-end, \"\"Special\"\"\nBook\")",
                "Author, with comma", "0012345678905", "9780012345678905",
                "Phase 11 Publisher", null, "en", null, null, 2, 2);
        bookDAO.add(book);
        Book inserted = bookDAO.search("End-to-end", 0, 10).books().get(0);
        require(inserted.availableCopies() == 2, "New book inventory is incorrect.");
        Book duplicate = new Book(0, "Duplicate ISBN", "Author", book.isbn(), null,
                null, null, null, null, null, 1, 1);
        expectIllegalArgument(() -> bookDAO.add(duplicate), "Duplicate ISBN must be rejected.");

        Book secondBook = new Book(0, "Single copy concurrency test", "Author",
                "PH11-" + UUID.randomUUID(), null, "Testing", null, "en", null, null, 1, 1);
        bookDAO.add(secondBook);
        Book singleCopy = bookDAO.search("Single copy concurrency test", 0, 5).books().get(0);

        LibraryService libraryService = new LibraryService();
        Transaction transaction = libraryService.issueBook(member.memberId(), inserted.bookId(), 14);
        require(transaction.dueDate().equals(LocalDate.parse(transaction.issueDate()).plusDays(14).toString()),
                "Default due-date calculation is incorrect.");
        require(bookDAO.findById(inserted.bookId()).availableCopies() == 1,
                "Issue did not decrement inventory.");
        expectIllegalArgument(() -> libraryService.issueBook(member.memberId(), inserted.bookId(), 14),
                "Duplicate active borrowing must be rejected.");
        require(bookDAO.findById(inserted.bookId()).availableCopies() == 1,
                "Rejected duplicate issue changed inventory.");

        Member inactive = memberDAO.create("Inactive Test Member", null, null, null);
        memberDAO.setActive(inactive.memberId(), false);
        expectIllegalArgument(() -> libraryService.issueBook(inactive.memberId(), singleCopy.bookId(), 14),
                "Inactive member issue must be rejected.");
        require(bookDAO.findById(singleCopy.bookId()).availableCopies() == 1,
                "Inactive member rejection changed inventory.");
        memberDAO.setActive(inactive.memberId(), true);

        testConcurrentIssue(libraryService, bookDAO, memberDAO, singleCopy);
        Member noStockMember = memberDAO.create("No stock test", null, null, null);
        expectIllegalArgument(() -> libraryService.issueBook(
                        noStockMember.memberId(), singleCopy.bookId(), 14),
                "Issue without available copies must be rejected.");
        require(bookDAO.findById(singleCopy.bookId()).availableCopies() == 0,
                "Unavailable-book rejection changed inventory.");

        Book rollbackBook = new Book(0, "Issue rollback test", "Author",
                "PH11-RB-" + UUID.randomUUID(), null, "Testing", null, "en", null, null, 1, 1);
        bookDAO.add(rollbackBook);
        Book rollbackCandidate = bookDAO.search("Issue rollback test", 0, 5).books().get(0);
        Member rollbackMember = memberDAO.create("Issue rollback member", null, null, null);
        createActivityFailureTrigger("BOOK_ISSUED");
        boolean issueRolledBack = false;
        try {
            libraryService.issueBook(rollbackMember.memberId(), rollbackCandidate.bookId(), 14);
        } catch (SQLException expected) {
            issueRolledBack = true;
        } finally {
            dropActivityFailureTrigger();
        }
        require(issueRolledBack
                        && bookDAO.findById(rollbackCandidate.bookId()).availableCopies() == 1
                        && countLoans(rollbackCandidate.bookId()) == 0,
                "Failed issue transaction did not roll back inventory and loan.");

        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE issued_books SET due_date=date('now','-2 days') WHERE transaction_id=?")) {
            statement.setString(1, transaction.transactionId());
            require(statement.executeUpdate() == 1, "Could not set test loan overdue.");
        }
        FineService fineService = new FineService();
        require(fineService.previewReturn(transaction.transactionId()).fineAmount() == 10.0,
                "Expected ₹10 fine for two overdue days.");
        fineService.returnBook(transaction.transactionId());
        require("RETURNED".equals(loadStatus(transaction.transactionId())),
                "Return status was not updated.");
        require(bookDAO.findById(inserted.bookId()).availableCopies() == 2,
                "Return did not restore inventory.");
        require(memberDAO.loadBorrowingHistory(member.memberId()).get(0).status().equals("RETURNED"),
                "Member borrowing history did not update.");
        expectIllegalArgument(() -> fineService.returnBook(transaction.transactionId()),
                "A duplicate return must be rejected.");
        require(bookDAO.findById(inserted.bookId()).availableCopies() == 2,
                "Duplicate return changed inventory.");

        int fineId = findFineId(transaction.transactionId());
        FineDAO fineDAO = new FineDAO();
        fineService.setFinePerDayAmount(new BigDecimal("7.25"));
        require(fineDAO.search(member.memberId(), "", 0, 10).fines().get(0)
                        .totalFine().compareTo(new BigDecimal("10.00")) == 0,
                "Changing the fine rate altered an already-finalized fine.");
        fineService.setFinePerDayAmount(new BigDecimal("5.00"));
        expectIllegalArgument(() -> fineDAO.makePayment(fineId, BigDecimal.ZERO,
                UUID.randomUUID().toString()), "Zero fine payment must be rejected.");
        expectIllegalArgument(() -> fineDAO.makePayment(fineId, new BigDecimal("-0.01"),
                UUID.randomUUID().toString()), "Negative fine payment must be rejected.");
        fineDAO.makePayment(fineId, new BigDecimal("3.25"), UUID.randomUUID().toString());
        require(fineDAO.search(member.memberId(), "PARTIAL", 0, 10).totalFines() == 1,
                "Partial payment status/search failed.");
        require(fineDAO.loadPaymentHistory(fineId).size() == 1,
                "Payment history is missing the partial payment.");
        fineDAO.makePayment(fineId, new BigDecimal("6.75"), UUID.randomUUID().toString());
        require(fineDAO.search(member.memberId(), "PAID", 0, 10).totalFines() == 1,
                "Full payment status/search failed.");
        expectIllegalArgument(() -> fineDAO.makePayment(fineId, new BigDecimal("0.01"),
                UUID.randomUUID().toString()), "Overpayment must be rejected.");

        DashboardDAO.Statistics statistics = new DashboardDAO().loadStatistics();
        require(statistics.outstandingFines() == dashboardOutstandingFines(),
                "Dashboard fine total differs from the database.");
        require(statistics.registeredMembers() == countMembers(),
                "Dashboard member total differs from the database.");

        testReportsAndExport(transaction.transactionId(), member.memberId());
        testForeignKeyRestrictions(bookDAO, memberDAO, inserted.bookId(), member.memberId());
        testPersistenceAfterReconnect(member.memberId(), workflowDatabase);
        require(foreignKeyViolations() == 0, "Foreign-key integrity check failed.");
    }

    private static void testAuthentication() throws Exception {
        AdminDAO adminDAO = new AdminDAO();
        testAdminUsername = "phase11-" + UUID.randomUUID().toString().substring(0, 12);
        testAdminPassword = "Phase11-" + UUID.randomUUID() + "-Aa1!";
        char[] password = testAdminPassword.toCharArray();
        require(adminDAO.createAdmin(testAdminUsername, password), "Admin creation failed.");
        require(Arrays.equals(password, new char[password.length]),
                "Admin password buffer should be cleared.");
        require(adminDAO.authenticate(testAdminUsername, testAdminPassword.toCharArray()),
                "Valid admin login failed.");
        require(!adminDAO.authenticate(testAdminUsername, "wrong-password".toCharArray()),
                "Invalid admin password was accepted.");
        require(!adminDAO.authenticate("missing-user", "wrong-password".toCharArray()),
                "Unknown admin was accepted.");
        require(!adminDAO.authenticate("", "wrong-password".toCharArray()),
                "Empty username was accepted.");
        require(!adminDAO.authenticate(testAdminUsername, new char[0]),
                "Empty password was accepted.");
        String firstHash = storedAdminHash(testAdminUsername);
        require(firstHash.startsWith("PBKDF2-SHA256$") && !firstHash.contains(testAdminPassword),
                "Stored administrator credential is not hashed.");
        char[] samePassword = testAdminPassword.toCharArray();
        String secondHash = PasswordUtils.hash(samePassword);
        require(!firstHash.equals(secondHash), "Password salts should be unique.");
    }

    private static void testCatalogueAndMemberOperations(int expectedCatalogueCount)
            throws Exception {
        BookDAO books = new BookDAO();
        require(books.search("", 0, 50).books().size() == Math.min(50, expectedCatalogueCount),
                "Catalogue pagination did not cap page size.");
        require(books.search("", 0, 50).totalBooks() == expectedCatalogueCount,
                "Copied catalogue baseline changed.");
        MemberDAO members = new MemberDAO();
        expectIllegalArgument(() -> members.create(" ", null, null, null),
                "Empty member name must be rejected.");
        Member invalid = new Member("MEM-PHASE11", "Bad Email", null,
                "invalid", "abc", null, "ACTIVE");
        expectIllegalArgument(() -> members.update(invalid), "Invalid email must be rejected.");
        Member invalidPhone = new Member("MEM-PHASE11", "Bad Phone", null,
                "valid@example.test", "abc", null, "ACTIVE");
        expectIllegalArgument(() -> members.update(invalidPhone), "Invalid phone must be rejected.");
        expectIllegalArgument(() -> books.search("", -1, 50), "Invalid page must be rejected.");
    }

    private static void testConcurrentIssue(LibraryService service, BookDAO books,
                                            MemberDAO members, Book book) throws Exception {
        Member first = members.create("Concurrency one", null, null, null);
        Member second = members.create("Concurrency two", null, null, null);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> one = executor.submit(() -> tryIssue(start, service, first.memberId(), book.bookId()));
            Future<Boolean> two = executor.submit(() -> tryIssue(start, service, second.memberId(), book.bookId()));
            start.countDown();
            int successful = (one.get() ? 1 : 0) + (two.get() ? 1 : 0);
            require(successful == 1, "Only one issue may claim a single available copy.");
            require(books.findById(book.bookId()).availableCopies() == 0,
                    "Concurrent issue inventory count is incorrect.");
        } finally {
            executor.shutdownNow();
        }
    }

    private static boolean tryIssue(CountDownLatch start, LibraryService service,
                                    String memberId, int bookId) throws Exception {
        start.await();
        try {
            service.issueBook(memberId, bookId, 14);
            return true;
        } catch (IllegalArgumentException expected) {
            return false;
        }
    }

    private static void testReportsAndExport(String transactionId, String memberId) throws Exception {
        ReportDAO dao = new ReportDAO();
        for (ReportType type : ReportType.values()) {
            PageResult result = dao.loadPage(new ReportFilter(type, "", "", "", ""), 0, 10);
            require(!result.headers().isEmpty(), "No report headers for " + type);
        }
        PageResult loans = dao.loadPage(new ReportFilter(ReportType.MEMBER_BORROWING_HISTORY,
                transactionId, "", "", ""), 0, 1);
        require(loans.totalRecords() == 1 && loans.rows().size() == 1,
                "Transaction search or report pagination failed.");
        PageResult paidFine = dao.loadPage(new ReportFilter(ReportType.FINE_COLLECTION,
                memberId, "PAID", "", ""), 0, 10);
        require(paidFine.totalRecords() == 1 && paidFine.summary().metricValue().equals("10.00"),
                "Financial report amount does not match paid fine.");
        PageResult payments = dao.loadPage(new ReportFilter(ReportType.PAYMENT_HISTORY,
                memberId, "", LocalDate.now().toString(), LocalDate.now().toString()), 0, 10);
        require(payments.totalRecords() == 2 && payments.summary().metricValue().equals("10.00"),
                "Payment history report total is incorrect.");

        ReportFilter filter = new ReportFilter(ReportType.BOOK_CATALOGUE,
                "End-to-end", "", "", "");
        List<String> headers = dao.headers(filter.type());
        Path csv = Files.createTempFile("phase11-", ".csv");
        try {
            long exported = CSVExporter.export(csv, true, headers, filter, new ReportService());
            String contents = Files.readString(csv, StandardCharsets.UTF_8);
            require(exported == 1, "CSV export did not include complete filtered results.");
            require(contents.contains("'0012345678905"), "ISBN was not exported as text.");
            require(contents.contains("\"'=HYPERLINK(\"\"https://example.invalid\"\""),
                    "CSV formula injection was not neutralized.");
            require(contents.contains("\"'=HYPERLINK(\"\"https://example.invalid\"\",\"\"End-to-end, \"\"\"\"Special\"\"\"\""),
                    "CSV commas/quotes were not escaped.");
            require(contents.contains("\nBook\""), "Multiline book title was not exported.");
            boolean badDestinationRejected = false;
            try {
                CSVExporter.export(csv.resolveSibling("missing-folder").resolve("report.csv"),
                        false, headers, filter, new ReportService());
            } catch (java.io.IOException expected) {
                badDestinationRejected = true;
            }
            require(badDestinationRejected, "Invalid CSV destination should be reported.");
        } finally {
            Files.deleteIfExists(csv);
        }
    }

    private static void testForeignKeyRestrictions(BookDAO books, MemberDAO members,
                                                  int bookId, String memberId) throws Exception {
        expectSQLException(() -> books.delete(bookId),
                "Deleting a book with loan history should be blocked.");
        expectIllegalArgument(() -> members.delete(memberId),
                "Deleting a member with loan history should be blocked.");
    }

    private static void testPersistenceAfterReconnect(String memberId, Path database) throws Exception {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT name FROM members WHERE member_id=?")) {
            statement.setString(1, memberId);
            try (ResultSet rs = statement.executeQuery()) {
                require(rs.next(), "Test member did not persist.");
            }
        }
        System.setProperty("library.db.path", database.toString());
        require(new AdminDAO().authenticate(testAdminUsername, testAdminPassword.toCharArray()),
                "Admin login failed after reconnect.");
    }

    private static void testConnectionFailure(Path temporaryDirectory, Path database) throws Exception {
        System.setProperty("library.db.path", temporaryDirectory.toString());
        boolean failedClearly = false;
        try {
            DBConnection.getConnection();
        } catch (SQLException expected) {
            failedClearly = true;
        } finally {
            System.setProperty("library.db.path", database.toString());
        }
        require(failedClearly, "Invalid database destination should report a connection error.");
    }

    private static void assertSchemaTables() throws Exception {
        List<String> expected = List.of("admin", "books", "members", "issued_books", "fines",
                "fine_payments", "activity_logs", "library_settings");
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT name FROM sqlite_master WHERE type='table'");
             ResultSet rs = statement.executeQuery()) {
            java.util.Set<String> actual = new java.util.HashSet<>();
            while (rs.next()) {
                actual.add(rs.getString(1));
            }
            require(actual.containsAll(expected), "One or more database tables were not initialized.");
        }
    }

    private static String loadStatus(String transactionId) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT status FROM issued_books WHERE transaction_id=?")) {
            statement.setString(1, transactionId);
            try (ResultSet rs = statement.executeQuery()) {
                require(rs.next(), "Test transaction is missing.");
                return rs.getString(1);
            }
        }
    }

    private static int findFineId(String transactionId) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT fine_id FROM fines WHERE transaction_id=?")) {
            statement.setString(1, transactionId);
            try (ResultSet rs = statement.executeQuery()) {
                require(rs.next(), "Return did not create an overdue fine.");
                return rs.getInt(1);
            }
        }
    }

    private static double dashboardOutstandingFines() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     SELECT COALESCE(SUM(fine_amount_cents - paid_amount_cents), 0)
                     FROM fines
                     WHERE fine_amount_cents > paid_amount_cents
                     """);
             ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("Outstanding fine total query returned no result.");
            }
            return resultSet.getLong(1) / 100.0;
        }
    }

    private static long countMembers() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM members");
             ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("Member count query returned no result.");
            }
            return resultSet.getLong(1);
        }
    }

    private static void createActivityFailureTrigger(String activityType) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TRIGGER phase11_fail_activity BEFORE INSERT ON activity_logs "
                    + "WHEN NEW.activity_type='" + activityType + "' "
                    + "BEGIN SELECT RAISE(ABORT,'forced test rollback'); END");
        }
    }

    private static void dropActivityFailureTrigger() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("DROP TRIGGER IF EXISTS phase11_fail_activity");
        }
    }

    private static int countLoans(int bookId) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT COUNT(*) FROM issued_books WHERE book_id=?")) {
            statement.setInt(1, bookId);
            try (ResultSet rs = statement.executeQuery()) {
                require(rs.next(), "Loan count query returned no result.");
                return rs.getInt(1);
            }
        }
    }

    private static String storedAdminHash(String username) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT password_hash FROM admin WHERE username=?")) {
            statement.setString(1, username);
            try (ResultSet rs = statement.executeQuery()) {
                require(rs.next(), "Test admin is missing.");
                return rs.getString(1);
            }
        }
    }

    private static int foreignKeyViolations() throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("PRAGMA foreign_key_check")) {
            int count = 0;
            while (rs.next()) {
                count++;
            }
            return count;
        }
    }

    private static Snapshot snapshot(Path database) throws SQLException {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            long books = scalar(statement, "SELECT COUNT(*) FROM books");
            String catalogueFingerprint = catalogueFingerprint(statement);
            return new Snapshot(books, catalogueFingerprint,
                    scalar(statement, "SELECT COUNT(*) FROM admin"),
                    scalar(statement, "SELECT COUNT(*) FROM members"),
                    scalar(statement, "SELECT COUNT(*) FROM issued_books"),
                    scalar(statement, "SELECT COUNT(*) FROM fines"),
                    scalar(statement, "SELECT COUNT(*) FROM fine_payments"),
                    scalar(statement, "SELECT COUNT(*) FROM activity_logs"),
                    stringScalar(statement, "SELECT setting_value FROM library_settings WHERE setting_key='fine_per_day'"),
                    stringScalar(statement, "SELECT setting_value FROM library_settings WHERE setting_key='borrowing_period_days'"));
        }
    }

    private static String catalogueFingerprint(Statement statement) throws SQLException {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required for catalogue integrity checks.", exception);
        }
        try (ResultSet rs = statement.executeQuery("""
                SELECT book_id, title, authors, isbn, isbn13, publisher,
                       publication_date, language_code, total_copies, available_copies
                FROM books ORDER BY book_id
                """)) {
            while (rs.next()) {
                for (int column = 1; column <= 10; column++) {
                    String value = rs.getString(column);
                    byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
                    digest.update((byte) (bytes.length >>> 24));
                    digest.update((byte) (bytes.length >>> 16));
                    digest.update((byte) (bytes.length >>> 8));
                    digest.update((byte) bytes.length);
                    digest.update(bytes);
                }
            }
        }
        return java.util.HexFormat.of().formatHex(digest.digest());
    }

    private static long scalar(Statement statement, String sql) throws SQLException {
        try (ResultSet rs = statement.executeQuery(sql)) {
            require(rs.next(), "Snapshot query returned no result.");
            return rs.getLong(1);
        }
    }

    private static String stringScalar(Statement statement, String sql) throws SQLException {
        try (ResultSet rs = statement.executeQuery(sql)) {
            require(rs.next(), "Settings snapshot query returned no result.");
            return rs.getString(1);
        }
    }

    private static void expectIllegalArgument(ThrowingAction action, String message) throws Exception {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void expectSQLException(ThrowingAction action, String message) throws Exception {
        try {
            action.run();
        } catch (SQLException expected) {
            return;
        }
        throw new AssertionError(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void deleteTree(Path directory) throws Exception {
        if (!Files.exists(directory)) {
            return;
        }
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    @FunctionalInterface
    private interface ThrowingAction {
        void run() throws Exception;
    }

    private record Snapshot(long books, String catalogueFingerprint, long admins, long members,
                            long transactions, long fines, long payments, long activities,
                            String fineRate, String borrowingPeriod) {
    }
}
