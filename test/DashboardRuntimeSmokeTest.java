import dao.AdminDAO;
import database.DatabaseInitializer;
import views.DashboardFrame;
import views.ReportsPanel;
import views.LoginFrame;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;

/**
 * Exercises the real login-to-dashboard transition and each dashboard navigation card.
 */
public final class DashboardRuntimeSmokeTest {
    private static final List<String> PAGES = List.of(
            "Dashboard", "Book Management", "Member Management", "Issue Book",
            "Return Book", "Fine Management", "Reports");

    private DashboardRuntimeSmokeTest() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) {
            throw new IllegalArgumentException("Usage: DashboardRuntimeSmokeTest <screenshot-directory>");
        }
        if (GraphicsEnvironment.isHeadless()) {
            throw new IllegalStateException("A visible desktop is required for this smoke test.");
        }

        Path screenshotDirectory = Path.of(args[0]).toAbsolutePath().normalize();
        Files.createDirectories(screenshotDirectory);
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        Thread.setDefaultUncaughtExceptionHandler((thread, exception) -> {
            uncaught.compareAndSet(null, exception);
            exception.printStackTrace(System.err);
        });

        String username = "smoke-" + UUID.randomUUID().toString().substring(0, 12);
        String loginPassword = "Smoke-" + UUID.randomUUID() + "-Aa1!";
        DatabaseInitializer.initialize();
        char[] password = loginPassword.toCharArray();
        if (!new AdminDAO().createAdmin(username, password)) {
            Arrays.fill(password, '\0');
            throw new IllegalStateException("Could not create the disposable smoke-test administrator.");
        }

        Main.main(new String[0]);
        LoginFrame login = waitForLogin(Duration.ofSeconds(10));
        if (login == null) {
            throw new AssertionError("Main did not open the login window.");
        }

        Thread.sleep(800);
        SwingUtilities.invokeAndWait(() -> {
            setField(login, "usernameField", username);
            setPasswordField(login, "passwordField", loginPassword);
            ((JButton) getField(login, "loginButton")).doClick();
        });

        DashboardFrame dashboard = waitForDashboard(uncaught, Duration.ofSeconds(15));
        if (dashboard == null) {
            throw new AssertionError("Authentication completed but DashboardFrame did not open.");
        }
        System.out.println("PASS: real login opened a visible DashboardFrame.");

        Robot robot = new Robot();
        robot.setAutoDelay(100);
        for (String page : PAGES) {
            SwingUtilities.invokeAndWait(() -> {
                JButton navigation = findNavigationButton(dashboard, page);
                if (navigation == null) {
                    throw new AssertionError("Sidebar button missing: " + page);
                }
                navigation.doClick();
                String selected = (String) getField(dashboard, "selectedPage");
                if (!page.equals(selected)) {
                    throw new AssertionError("Expected page " + page + ", got " + selected);
                }
                Container pageContainer = (Container) getField(dashboard, "pageContainer");
                Component[] cards = pageContainer.getComponents();
                int expectedIndex = PAGES.indexOf(page);
                for (int index = 0; index < cards.length; index++) {
                    if (cards[index].isVisible() != (index == expectedIndex)) {
                        throw new AssertionError("CardLayout did not show only the " + page
                                + " card (visible card index " + index + ").");
                    }
                }
            });
            robot.waitForIdle();
            robot.delay(500);
            if (uncaught.get() != null) {
                throw new AssertionError("An exception occurred while opening " + page, uncaught.get());
            }
            BufferedImage image = robot.createScreenCapture(
                    dashboard.getGraphicsConfiguration().getBounds());
            ImageIO.write(image, "png", screenshotDirectory.resolve(fileName(page)).toFile());
            System.out.println("PASS: sidebar opened " + page + ".");
        }
        SwingUtilities.invokeAndWait(() -> {
            ReportsPanel reports = (ReportsPanel) getField(dashboard, "reportsPanel");
            @SuppressWarnings("unchecked")
            JComboBox<Object> reportTypes =
                    (JComboBox<Object>) getField(reports, "reportType");
            for (int index = 0; index < reportTypes.getItemCount(); index++) {
                reportTypes.setSelectedIndex(index);
            }
        });
        if (uncaught.get() != null) {
            throw new AssertionError("Selecting report types raised an exception.", uncaught.get());
        }
        System.out.println("PASS: all report types initialize their status filters.");

        SwingUtilities.invokeAndWait(() -> {
            Timer acceptLogout = new Timer(300, event -> {
                for (Window window : Window.getWindows()) {
                    if (window instanceof JDialog dialog
                            && dialog.getTitle().contains("Confirm Logout")) {
                        JButton yes = findButton(dialog, "Yes");
                        if (yes != null) {
                            yes.doClick();
                        }
                    }
                }
            });
            acceptLogout.setRepeats(false);
            acceptLogout.start();
            JButton logout = findNavigationButton(dashboard, "Logout");
            if (logout == null) {
                throw new AssertionError("Logout button missing from sidebar.");
            }
            logout.doClick();
        });
        waitForUi();
        boolean loginVisible = Arrays.stream(Window.getWindows())
                .filter(LoginFrame.class::isInstance)
                .map(LoginFrame.class::cast)
                .anyMatch(JFrame::isVisible);
        if (!loginVisible || uncaught.get() != null) {
            throw new AssertionError("Logout did not return to login.", uncaught.get());
        }
        System.out.println("PASS: Logout returned to the login screen.");

        SwingUtilities.invokeAndWait(() -> {
            for (Window window : Window.getWindows()) {
                window.dispose();
            }
        });
        System.out.println("PASS: dashboard and all sidebar pages rendered without uncaught exceptions.");
        System.exit(0);
    }

    private static DashboardFrame waitForDashboard(AtomicReference<Throwable> uncaught,
                                                    Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (uncaught.get() != null) {
                throw new AssertionError("Uncaught exception during login/dashboard construction.",
                        uncaught.get());
            }
            for (Window window : Window.getWindows()) {
                if (window instanceof DashboardFrame dashboard && dashboard.isVisible()) {
                    return dashboard;
                }
            }
            Thread.sleep(100);
        }
        return null;
    }

    private static LoginFrame waitForLogin(Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            for (Window window : Window.getWindows()) {
                if (window instanceof LoginFrame login && login.isVisible()) {
                    return login;
                }
            }
            Thread.sleep(100);
        }
        return null;
    }

    private static JButton findNavigationButton(Container root, String page) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton button && button.getText().contains(page)) {
                return button;
            }
            if (component instanceof Container child) {
                JButton match = findNavigationButton(child, page);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private static JButton findButton(Container root, String label) {
        for (Component component : root.getComponents()) {
            if (component instanceof JButton button && label.equalsIgnoreCase(button.getText())) {
                return button;
            }
            if (component instanceof Container child) {
                JButton match = findButton(child, label);
                if (match != null) {
                    return match;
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
            throw new IllegalStateException("Could not inspect " + name, exception);
        }
    }

    private static void setField(Object target, String name, String value) {
        ((javax.swing.JTextField) getField(target, name)).setText(value);
    }

    private static void setPasswordField(Object target, String name, String value) {
        ((javax.swing.JPasswordField) getField(target, name)).setText(value);
    }

    private static void waitForUi() throws Exception {
        SwingUtilities.invokeAndWait(() -> { });
        Thread.sleep(350);
        SwingUtilities.invokeAndWait(() -> { });
    }

    private static String fileName(String page) {
        return page.toLowerCase(java.util.Locale.ROOT).replace(' ', '-') + ".png";
    }
}
