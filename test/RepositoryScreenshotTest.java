import dao.AdminDAO;
import dao.BookDAO;
import dao.MemberDAO;
import database.DBConnection;
import database.DatabaseInitializer;
import models.Book;
import models.Transaction;
import services.FineService;
import services.LibraryService;
import views.DashboardFrame;
import views.LoginFrame;

import javax.imageio.ImageIO;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Captures genuine application-window screenshots using a disposable fictional database.
 */
public final class RepositoryScreenshotTest {
    private static final List<String> PAGES = List.of(
            "Dashboard", "Book Management", "Member Management", "Issue Book",
            "Return Book", "Fine Management", "Reports");

    private RepositoryScreenshotTest() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("Usage: RepositoryScreenshotTest <screenshot-directory>");
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("A visible desktop is required to capture application screenshots.");
        }

        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.setDefaultUncaughtExceptionHandler((thread, exception) -> {
            uncaught.compareAndSet(null, exception);
            exception.printStackTrace(System.err);
        });

        Path screenshotDirectory = Path.of(args[0]).toAbsolutePath().normalize();
        Files.createDirectories(screenshotDirectory);
        String password = prepareFictionalDemoDatabase();

        try {
            Main.main(new String[0]);
            LoginFrame login = waitForWindow(LoginFrame.class, 10_000);
            if (login == null) {
                throw new AssertionError("Application did not open the login window.");
            }
            Thread.sleep(800);
            Robot robot = new Robot();
            robot.setAutoDelay(100);
            captureWindow(robot, login, screenshotDirectory.resolve("login.png"));

            SwingUtilities.invokeAndWait(() -> {
                setField(login, "usernameField", "demo_admin");
                setField(login, "passwordField", password);
                ((JButton) getField(login, "loginButton")).doClick();
            });

            DashboardFrame dashboard = waitForWindow(DashboardFrame.class, 15_000);
            if (dashboard == null) {
                throw new AssertionError("Demo administrator login did not open the dashboard.",
                        uncaught.get());
            }
            robot.waitForIdle();
            robot.delay(1_000);
            captureWindow(robot, dashboard, screenshotDirectory.resolve("dashboard.png"));

            for (String page : PAGES) {
                SwingUtilities.invokeAndWait(() -> {
                    JButton navigation = findNavigationButton(dashboard, page);
                    if (navigation == null) {
                        throw new AssertionError("Sidebar button missing: " + page);
                    }
                    navigation.doClick();
                    if (!page.equals(getField(dashboard, "selectedPage"))) {
                        throw new AssertionError("Sidebar did not select " + page + ".");
                    }
                    Container pageContainer = (Container) getField(dashboard, "pageContainer");
                    int visibleCards = 0;
                    for (Component card : pageContainer.getComponents()) {
                        if (card.isVisible()) {
                            visibleCards++;
                        }
                    }
                    if (visibleCards != 1) {
                        throw new AssertionError("Expected one visible page card, found " + visibleCards);
                    }
                });
                waitForScreenUpdates(robot);
                if (uncaught.get() != null) {
                    throw new AssertionError("Unexpected UI exception on " + page, uncaught.get());
                }
                if (!page.equals("Dashboard")) {
                    captureWindow(robot, dashboard, screenshotDirectory.resolve(fileName(page)));
                }
                System.out.println("Captured application window: " + page);
            }

            SwingUtilities.invokeAndWait(() -> {
                Object reports = getField(dashboard, "reportsPanel");
                @SuppressWarnings("unchecked")
                JComboBox<Object> reportTypes =
                        (JComboBox<Object>) getField(reports, "reportType");
                if (reportTypes.getItemCount() == 0) {
                    throw new AssertionError("Reports panel did not initialize report types.");
                }
                reportTypes.setSelectedIndex(0);
            });
            waitForScreenUpdates(robot);
            if (uncaught.get() != null) {
                throw new AssertionError("Unexpected exception while initializing report filters.",
                        uncaught.get());
            }
            captureWindow(robot, dashboard, screenshotDirectory.resolve("reports.png"));
            System.out.println("PASS: captured login and all seven dashboard views using fictional demo data.");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                for (Window window : Window.getWindows()) {
                    window.dispose();
                }
            });
        }
    }

    private static String prepareFictionalDemoDatabase() throws Exception {
        DatabaseInitializer.initialize();
        String password = "Demo-" + UUID.randomUUID() + "-Aa1!";
        char[] passwordChars = password.toCharArray();
        if (!new AdminDAO().createAdmin("demo_admin", passwordChars)) {
            Arrays.fill(passwordChars, '\0');
            throw new IllegalStateException("Could not create the disposable demo administrator.");
        }

        BookDAO books = new BookDAO();
        books.add(new Book(0, "A Practical Guide to Libraries", "Jordan Example",
                "DEMO-ISBN-0001", "9780000000001", "Example Press", null, "eng",
                4.8, 240, 3, 3));
        books.add(new Book(0, "Designing Reliable Data Systems", "Riley Sample",
                "DEMO-ISBN-0002", "9780000000002", "Sample House", null, "eng",
                4.6, 310, 2, 2));
        String memberId = new MemberDAO().create("Avery Example", "Library Demo",
                "avery@example.test", "+1 555 0100").memberId();

        Book activeBook = books.search("A Practical Guide", 0, 5).books().get(0);
        Book lateBook = books.search("Designing Reliable", 0, 5).books().get(0);
        LibraryService libraryService = new LibraryService();
        libraryService.issueBook(memberId, activeBook.bookId(), 14);
        Transaction lateLoan = libraryService.issueBook(memberId, lateBook.bookId(), 14);
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE issued_books
                     SET due_date = ?, status = 'OVERDUE'
                     WHERE transaction_id = ?
                     """)) {
            statement.setString(1, LocalDate.now().minusDays(2).toString());
            statement.setString(2, lateLoan.transactionId());
            if (statement.executeUpdate() != 1) {
                throw new IllegalStateException("Could not prepare the fictional overdue loan.");
            }
        }

        new FineService().returnBook(lateLoan.transactionId());
        int fineId;
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT fine_id FROM fines WHERE transaction_id = ?")) {
            statement.setString(1, lateLoan.transactionId());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalStateException("The fictional overdue return did not create a fine.");
                }
                fineId = resultSet.getInt("fine_id");
            }
        }
        new FineService().recordPayment(fineId, new java.math.BigDecimal("2.50"),
                "SCREENSHOT-" + UUID.randomUUID());
        return password;
    }

    private static <T extends Window> T waitForWindow(Class<T> type, long timeoutMillis)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        while (System.nanoTime() < deadline) {
            for (Window window : Window.getWindows()) {
                if (type.isInstance(window) && window.isVisible()) {
                    return type.cast(window);
                }
            }
            Thread.sleep(20);
        }
        return null;
    }

    private static void waitForScreenUpdates(Robot robot) throws InterruptedException {
        robot.waitForIdle();
        robot.delay(900);
    }

    private static void captureWindow(Robot robot, JFrame frame, Path destination)
            throws Exception {
        if (!frame.isVisible()) {
            throw new AssertionError("Cannot capture a hidden application window.");
        }
        frame.toFront();
        frame.requestFocus();
        frame.repaint();
        robot.waitForIdle();
        robot.delay(250);
        Point location = frame.getContentPane().getLocationOnScreen();
        Rectangle bounds = new Rectangle(location.x, location.y,
                frame.getContentPane().getWidth(), frame.getContentPane().getHeight());
        BufferedImage screenshot = robot.createScreenCapture(bounds);
        ImageIO.write(screenshot, "png", destination.toFile());
    }

    private static JButton findNavigationButton(Container root, String page) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton button && button.getText().contains(page)) {
                return button;
            }
            if (component instanceof Container child) {
                JButton result = findNavigationButton(child, page);
                if (result != null) {
                    return result;
                }
            }
        }
        return null;
    }

    private static Object getField(Object target, String name) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not read " + name, exception);
        }
    }

    private static void setField(Object target, String name, String value) {
        try {
            Field field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            if (field.getType() == String.class) {
                field.set(target, value);
            } else {
                Object component = field.get(target);
                if (component instanceof javax.swing.JTextField textField) {
                    textField.setText(value);
                } else if (component instanceof javax.swing.JPasswordField passwordField) {
                    passwordField.setText(value);
                } else {
                    throw new IllegalArgumentException("Unsupported input field: " + name);
                }
            }
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not set " + name, exception);
        }
    }

    private static String fileName(String page) {
        return switch (page) {
            case "Book Management" -> "book-management.png";
            case "Member Management" -> "member-management.png";
            case "Issue Book" -> "issue-book.png";
            case "Return Book" -> "return-book.png";
            case "Fine Management" -> "fine-management.png";
            case "Reports" -> "reports.png";
            default -> throw new IllegalArgumentException("No screenshot file for " + page);
        };
    }
}
