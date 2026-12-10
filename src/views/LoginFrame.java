package views;

import dao.AdminDAO;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.concurrent.ExecutionException;

/**
 * Professional login window and initial administrator setup.
 */
@SuppressWarnings("serial")
public final class LoginFrame extends JFrame {
    private static final Color NAVY = new Color(29, 53, 87);
    private static final Color BLUE = new Color(69, 123, 157);
    private static final Color LIGHT = new Color(241, 245, 249);
    private static final Color TEXT = new Color(30, 41, 59);

    private final AdminDAO adminDAO = new AdminDAO();
    private final JTextField usernameField = new JTextField();
    private final JPasswordField passwordField = new JPasswordField();
    private final JLabel statusLabel = new JLabel(" ", SwingConstants.CENTER);
    private JButton loginButton;
    private JButton setupButton;

    public LoginFrame() {
        super("Library Management System - Login");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Rectangle usableBounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        int width = Math.min(820, Math.max(640, usableBounds.width - 48));
        int height = Math.min(500, Math.max(400, usableBounds.height - 48));
        setSize(width, height);
        setMinimumSize(new Dimension(Math.min(640, width), Math.min(400, height)));
        setLocationRelativeTo(null);
        setResizable(true);
        setContentPane(buildContent());

        passwordField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ENTER) {
                    attemptLogin();
                }
            }
        });

        checkInitialAccount();
    }

    private JPanel buildContent() {
        JPanel content = new JPanel(new BorderLayout());
        content.setBackground(LIGHT);

        JPanel left = new JPanel();
        left.setPreferredSize(new Dimension(300, 500));
        left.setBackground(NAVY);
        left.setLayout(new GridBagLayout());

        JLabel libraryIcon = new JLabel("LIBRARY", SwingConstants.CENTER);
        libraryIcon.setFont(new Font("Segoe UI", Font.BOLD, 28));
        libraryIcon.setForeground(Color.WHITE);

        JLabel tagline = new JLabel("Management System", SwingConstants.CENTER);
        tagline.setFont(new Font("Segoe UI", Font.PLAIN, 16));
        tagline.setForeground(new Color(220, 230, 242));

        GridBagConstraints leftConstraints = new GridBagConstraints();
        leftConstraints.gridx = 0;
        leftConstraints.gridy = 0;
        leftConstraints.insets = new Insets(5, 20, 5, 20);
        left.add(libraryIcon, leftConstraints);
        leftConstraints.gridy = 1;
        left.add(tagline, leftConstraints);

        JPanel right = new JPanel(new GridBagLayout());
        right.setBackground(Color.WHITE);
        right.setBorder(new EmptyBorder(40, 50, 35, 50));

        JLabel title = new JLabel("Administrator Login");
        title.setFont(new Font("Segoe UI", Font.BOLD, 25));
        title.setForeground(TEXT);

        JLabel usernameLabel = new JLabel("Username");
        usernameLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        usernameLabel.setForeground(TEXT);

        styleField(usernameField);

        JLabel passwordLabel = new JLabel("Password");
        passwordLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        passwordLabel.setForeground(TEXT);

        styleField(passwordField);

        JCheckBox showPassword = new JCheckBox("Show password");
        showPassword.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        showPassword.setForeground(TEXT);
        showPassword.setBackground(Color.WHITE);
        showPassword.setFocusPainted(false);
        showPassword.addActionListener(event -> passwordField.setEchoChar(
                showPassword.isSelected() ? (char) 0 : '•'));

        loginButton = primaryButton("Login");
        loginButton.addActionListener(this::loginAction);

        setupButton = secondaryButton("Create Initial Admin");
        setupButton.addActionListener(event -> openSetupDialog());

        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(new Color(185, 28, 28));

        GridBagConstraints constraints = new GridBagConstraints();
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.weightx = 1;
        constraints.gridx = 0;
        constraints.insets = new Insets(6, 0, 6, 0);

        constraints.gridy = 0;
        right.add(title, constraints);
        constraints.gridy = 1;
        constraints.insets = new Insets(24, 0, 5, 0);
        right.add(usernameLabel, constraints);
        constraints.gridy = 2;
        constraints.insets = new Insets(5, 0, 8, 0);
        right.add(usernameField, constraints);
        constraints.gridy = 3;
        constraints.insets = new Insets(8, 0, 5, 0);
        right.add(passwordLabel, constraints);
        constraints.gridy = 4;
        constraints.insets = new Insets(5, 0, 8, 0);
        right.add(passwordField, constraints);
        constraints.gridy = 5;
        right.add(showPassword, constraints);
        constraints.gridy = 6;
        constraints.insets = new Insets(14, 0, 7, 0);
        right.add(loginButton, constraints);
        constraints.gridy = 7;
        constraints.insets = new Insets(4, 0, 7, 0);
        right.add(setupButton, constraints);
        constraints.gridy = 8;
        right.add(statusLabel, constraints);

        content.add(left, BorderLayout.WEST);
        content.add(right, BorderLayout.CENTER);
        return content;
    }

    private void styleField(JTextField field) {
        field.setPreferredSize(new Dimension(380, 42));
        field.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        field.setForeground(TEXT);
        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1, true),
                new EmptyBorder(8, 12, 8, 12)));
    }

    private JButton primaryButton(String text) {
        JButton button = new JButton(text);
        button.setPreferredSize(new Dimension(380, 44));
        button.setFont(new Font("Segoe UI", Font.BOLD, 14));
        button.setForeground(Color.WHITE);
        button.setBackground(BLUE);
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setOpaque(true);
        return button;
    }

    private JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        button.setPreferredSize(new Dimension(380, 40));
        button.setFont(new Font("Segoe UI", Font.BOLD, 13));
        button.setForeground(BLUE.darker());
        button.setBackground(new Color(237, 242, 247));
        button.setFocusPainted(false);
        button.setBorder(BorderFactory.createLineBorder(new Color(203, 213, 225), 1, true));
        button.setOpaque(true);
        return button;
    }

    private void loginAction(ActionEvent event) {
        attemptLogin();
    }

    private void attemptLogin() {
        String username = usernameField.getText().trim();
        char[] password = passwordField.getPassword();

        if (username.isEmpty()) {
            statusLabel.setText("Please enter a username.");
            usernameField.requestFocusInWindow();
            Arrays.fill(password, '\0');
            return;
        }

        if (password.length == 0) {
            statusLabel.setText("Please enter a password.");
            passwordField.requestFocusInWindow();
            Arrays.fill(password, '\0');
            return;
        }

        setAuthenticationBusy(true);
        statusLabel.setForeground(new Color(71, 85, 105));
        statusLabel.setText("Checking administrator account...");
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws SQLException {
                return adminDAO.authenticate(username, password.clone());
            }

            @Override
            protected void done() {
                try {
                    if (!get()) {
                        statusLabel.setForeground(new Color(185, 28, 28));
                        statusLabel.setText("Invalid username or password.");
                        passwordField.setText("");
                        passwordField.requestFocusInWindow();
                        return;
                    }
                    statusLabel.setForeground(new Color(21, 128, 61));
                    statusLabel.setText("Login successful.");
                    try {
                        DashboardFrame dashboardFrame = new DashboardFrame(username);
                        dashboardFrame.setVisible(true);
                        dispose();
                    } catch (RuntimeException exception) {
                        exception.printStackTrace(System.err);
                        statusLabel.setForeground(new Color(185, 28, 28));
                        statusLabel.setText("Login succeeded, but the dashboard could not be opened.");
                        JOptionPane.showMessageDialog(LoginFrame.this,
                                "Your credentials were accepted, but the dashboard could not be opened.\n"
                                        + exception.getMessage(),
                                "Dashboard Error", JOptionPane.ERROR_MESSAGE);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showDatabaseError("Login was interrupted.");
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause();
                    showDatabaseError(cause == null ? "Login failed." : cause.getMessage());
                } finally {
                    Arrays.fill(password, '\0');
                    setAuthenticationBusy(false);
                }
            }
        }.execute();
    }

    private void setAuthenticationBusy(boolean busy) {
        loginButton.setEnabled(!busy);
        setupButton.setEnabled(!busy);
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
    }

    private void showDatabaseError(String message) {
        statusLabel.setForeground(new Color(185, 28, 28));
        statusLabel.setText("Database error. Please try again.");
        JOptionPane.showMessageDialog(this,
                message == null ? "Database operation failed." : message,
                "Database Error", JOptionPane.ERROR_MESSAGE);
    }

    private void checkInitialAccount() {
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws SQLException {
                return adminDAO.hasAdminAccounts();
            }

            @Override
            protected void done() {
                try {
                if (!get()) {
                    statusLabel.setText("No administrator account exists. Create one below.");
                    statusLabel.setForeground(new Color(180, 83, 9));
                    openSetupDialog();
                }
                } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                showDatabaseError("Checking administrator accounts was interrupted.");
                } catch (ExecutionException exception) {
                Throwable cause = exception.getCause();
                showDatabaseError(cause == null ? "Could not check administrator accounts."
                        : cause.getMessage());
                }
            }
        }.execute();
    }

    private void openSetupDialog() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(new EmptyBorder(10, 10, 10, 10));

        JTextField newUsername = new JTextField(20);
        JPasswordField newPassword = new JPasswordField(20);
        JPasswordField confirmPassword = new JPasswordField(20);

        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(6, 6, 6, 6);
        constraints.anchor = GridBagConstraints.WEST;

        constraints.gridx = 0;
        constraints.gridy = 0;
        panel.add(new JLabel("New username:"), constraints);
        constraints.gridy = 1;
        panel.add(newUsername, constraints);
        constraints.gridy = 2;
        panel.add(new JLabel("New password:"), constraints);
        constraints.gridy = 3;
        panel.add(newPassword, constraints);
        constraints.gridy = 4;
        panel.add(new JLabel("Confirm password:"), constraints);
        constraints.gridy = 5;
        panel.add(confirmPassword, constraints);

        int result = JOptionPane.showConfirmDialog(this, panel,
                "Create Initial Administrator", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE);

        if (result != JOptionPane.OK_OPTION) {
            return;
        }

        String username = newUsername.getText().trim();
        char[] password = newPassword.getPassword();
        char[] confirmation = confirmPassword.getPassword();

        if (username.length() < 3 || username.length() > 50) {
            showSetupError("Username must be between 3 and 50 characters.");
            clearPasswords(password, confirmation);
            return;
        }

        if (password.length < 8) {
            showSetupError("Password must contain at least 8 characters.");
            clearPasswords(password, confirmation);
            return;
        }

        if (!Arrays.equals(password, confirmation)) {
            showSetupError("Passwords do not match.");
            clearPasswords(password, confirmation);
            return;
        }

        setupButton.setEnabled(false);
        loginButton.setEnabled(false);
        statusLabel.setForeground(new Color(71, 85, 105));
        statusLabel.setText("Creating administrator account...");
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() throws SQLException {
                return adminDAO.createAdmin(username, password.clone());
            }

            @Override
            protected void done() {
                try {
                    if (get()) {
                        statusLabel.setText("Initial administrator created successfully.");
                        statusLabel.setForeground(new Color(21, 128, 61));
                        usernameField.setText(username);
                        passwordField.setText("");
                        usernameField.requestFocusInWindow();
                        JOptionPane.showMessageDialog(LoginFrame.this,
                                "Initial administrator account created. You can now log in.",
                                "Account Created", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        showSetupError("Could not create the administrator account.");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showSetupError("Administrator account creation was interrupted.");
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause();
                    showSetupError("Could not save the account: "
                            + (cause == null ? "database operation failed." : cause.getMessage()));
                } finally {
                    clearPasswords(password, confirmation);
                    setupButton.setEnabled(true);
                    loginButton.setEnabled(true);
                }
            }
        }.execute();
    }

    private void showSetupError(String message) {
        statusLabel.setText(message);
        statusLabel.setForeground(new Color(185, 28, 28));
        JOptionPane.showMessageDialog(this, message,
                "Account Setup Error", JOptionPane.ERROR_MESSAGE);
    }

    private void clearPasswords(char[] first, char[] second) {
        Arrays.fill(first, '\0');
        Arrays.fill(second, '\0');
    }

    public static void installLookAndFeel() {
        try {
            for (UIManager.LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    break;
                }
            }
            UIManager.put("Table.alternateRowColor", new Color(248, 250, 252));
        } catch (Exception ignored) {
        }
    }
}
