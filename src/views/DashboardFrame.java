package views;

import dao.DashboardDAO;
import dao.DashboardDAO.Activity;
import dao.DashboardDAO.Statistics;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Main application window, dashboard, and sidebar navigation.
 */
@SuppressWarnings("serial")
public final class DashboardFrame extends JFrame {
    private static final Color NAVY = new Color(24, 39, 67);
    private static final Color NAVY_LIGHT = new Color(37, 56, 88);
    private static final Color BLUE = new Color(55, 111, 160);
    private static final Color BACKGROUND = new Color(243, 246, 250);
    private static final Color TEXT = new Color(35, 48, 69);
    private static final Color MUTED = new Color(112, 126, 145);
    private static final String DASHBOARD_CARD = "Dashboard";

    private final String username;
    private final DashboardDAO dashboardDAO = new DashboardDAO();
    private final CardLayout pageLayout = new CardLayout();
    private final JPanel pageContainer = new JPanel(pageLayout);
    private final JLabel pageTitle = new JLabel(DASHBOARD_CARD);
    private final JLabel welcomeLabel = new JLabel();
    private final JLabel dateLabel = new JLabel();
    private final JLabel statusLabel = new JLabel(" ");
    private final JPanel statisticsGrid = new JPanel(new GridLayout(2, 4, 14, 14));
    private final Map<String, JButton> navigationButtons = new LinkedHashMap<>();
    private String selectedPage = DASHBOARD_CARD;
    private BookManagementPanel bookManagementPanel;
    private MemberManagementPanel memberManagementPanel;
    private IssueBookPanel issueBookPanel;
    private ReturnBookPanel returnBookPanel;
    private FineManagementPanel fineManagementPanel;
    private ReportsPanel reportsPanel;
    private final DefaultTableModel activityModel = new DefaultTableModel(
            new Object[]{"Activity", "Description", "Date and Time"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    public DashboardFrame(String username) {
        super("Library Management System");
        this.username = username;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        Rectangle usableBounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
                .getMaximumWindowBounds();
        int width = Math.max(700, Math.min(1240, usableBounds.width - 48));
        int height = Math.max(520, Math.min(800, usableBounds.height - 48));
        setMinimumSize(new Dimension(Math.min(900, width), Math.min(560, height)));
        setSize(width, height);
        setLocationRelativeTo(null);
        setContentPane(buildContent());
        refreshDashboard();
    }

    private JPanel buildContent() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BACKGROUND);
        root.add(buildSidebar(), BorderLayout.WEST);
        root.add(buildMainArea(), BorderLayout.CENTER);
        return root;
    }

    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(NAVY);
        sidebar.setPreferredSize(new Dimension(238, 0));

        JPanel brand = new JPanel(new BorderLayout(0, 5));
        brand.setBackground(NAVY);
        brand.setBorder(BorderFactory.createEmptyBorder(27, 21, 23, 16));

        JLabel brandTitle = new JLabel("\u25c8  LIBRARY");
        brandTitle.setFont(new Font("Segoe UI", Font.BOLD, 21));
        brandTitle.setForeground(Color.WHITE);

        JLabel brandSubtitle = new JLabel("Management System");
        brandSubtitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        brandSubtitle.setForeground(new Color(184, 199, 220));

        brand.add(brandTitle, BorderLayout.NORTH);
        brand.add(brandSubtitle, BorderLayout.SOUTH);
        sidebar.add(brand, BorderLayout.NORTH);

        JPanel navigation = new JPanel(new GridLayout(0, 1, 0, 5));
        navigation.setBackground(NAVY);
        navigation.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));

        String[][] items = {
                {"▦", "Dashboard"},
                {"▣", "Book Management"},
                {"♙", "Member Management"},
                {"↗", "Issue Book"},
                {"↙", "Return Book"},
                {"$", "Fine Management"},
                {"▤", "Reports"}
        };
        for (String[] item : items) {
            navigation.add(createNavigationButton(item[0] + "   " + item[1], item[1]));
        }
        sidebar.add(navigation, BorderLayout.CENTER);

        JButton logoutButton = createNavigationButton("\u21e6   Logout", "Logout");
        JPanel logoutPanel = new JPanel(new BorderLayout());
        logoutPanel.setBackground(NAVY);
        logoutPanel.setBorder(BorderFactory.createEmptyBorder(8, 12, 18, 12));
        logoutPanel.add(logoutButton, BorderLayout.CENTER);
        sidebar.add(logoutPanel, BorderLayout.SOUTH);

        return sidebar;
    }

    private JButton createNavigationButton(String label, String page) {
        JButton button = new JButton(label);
        navigationButtons.put(page, button);
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setFont(new Font("Segoe UI",
                page.equals(selectedPage) ? Font.BOLD : Font.PLAIN, 13));
        button.setForeground(page.equals(selectedPage) ? Color.WHITE : new Color(226, 234, 245));
        button.setBackground(page.equals(selectedPage) ? NAVY_LIGHT : NAVY);
        button.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 8));
        button.setFocusPainted(false);
        button.setOpaque(true);
        button.addActionListener(event -> navigate(page));
        button.addChangeListener(event -> {
            if (button.getModel().isRollover()) {
                button.setBackground(NAVY_LIGHT);
            } else {
                button.setBackground(page.equals(selectedPage) ? NAVY_LIGHT : NAVY);
            }
        });
        return button;
    }

    private JPanel buildMainArea() {
        JPanel main = new JPanel(new BorderLayout());
        main.setBackground(BACKGROUND);
        main.add(buildTopBar(), BorderLayout.NORTH);

        pageContainer.setBackground(BACKGROUND);
        pageContainer.add(buildDashboardPage(), DASHBOARD_CARD);
        bookManagementPanel = new BookManagementPanel(this::refreshDashboard);
        pageContainer.add(bookManagementPanel, "Book Management");
        memberManagementPanel = new MemberManagementPanel(this::refreshDashboard);
        pageContainer.add(memberManagementPanel, "Member Management");
        issueBookPanel = new IssueBookPanel(() -> {
            refreshDashboard();
            bookManagementPanel.refreshData();
        });
        pageContainer.add(issueBookPanel, "Issue Book");
        returnBookPanel = new ReturnBookPanel(() -> {
            refreshDashboard();
            bookManagementPanel.refreshData();
            memberManagementPanel.refreshData();
            issueBookPanel.refreshData();
        });
        pageContainer.add(returnBookPanel, "Return Book");
        fineManagementPanel = new FineManagementPanel(this::refreshDashboard);
        pageContainer.add(fineManagementPanel, "Fine Management");
        reportsPanel = new ReportsPanel();
        pageContainer.add(reportsPanel, "Reports");
        main.add(pageContainer, BorderLayout.CENTER);
        return main;
    }

    private JPanel buildTopBar() {
        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(Color.WHITE);
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(226, 232, 240)),
                BorderFactory.createEmptyBorder(17, 26, 17, 26)));

        pageTitle.setFont(new Font("Segoe UI", Font.BOLD, 20));
        pageTitle.setForeground(TEXT);

        JPanel account = new JPanel(new BorderLayout(16, 2));
        account.setOpaque(false);
        welcomeLabel.setText("Welcome, " + username);
        welcomeLabel.setFont(new Font("Segoe UI", Font.BOLD, 13));
        welcomeLabel.setForeground(TEXT);
        dateLabel.setText(LocalDate.now().format(DateTimeFormatter.ofPattern(
                "EEEE, d MMMM yyyy", Locale.getDefault())));
        dateLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        dateLabel.setForeground(MUTED);
        account.add(welcomeLabel, BorderLayout.NORTH);
        account.add(dateLabel, BorderLayout.SOUTH);

        topBar.add(pageTitle, BorderLayout.WEST);
        topBar.add(account, BorderLayout.EAST);
        return topBar;
    }

    private JPanel buildDashboardPage() {
        JPanel dashboard = new JPanel(new BorderLayout(0, 16));
        dashboard.setBackground(BACKGROUND);
        dashboard.setBorder(BorderFactory.createEmptyBorder(22, 26, 24, 26));

        JPanel intro = new JPanel(new BorderLayout());
        intro.setOpaque(false);
        JLabel heading = new JLabel("Library overview");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 22));
        heading.setForeground(TEXT);
        JLabel subheading = new JLabel("A real-time summary of your library");
        subheading.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subheading.setForeground(MUTED);
        intro.add(heading, BorderLayout.NORTH);
        intro.add(subheading, BorderLayout.SOUTH);

        statisticsGrid.setOpaque(false);
        JPanel top = new JPanel(new BorderLayout(0, 18));
        top.setOpaque(false);
        top.add(intro, BorderLayout.NORTH);
        top.add(statisticsGrid, BorderLayout.CENTER);

        JPanel recentPanel = buildActivitiesPanel();
        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.add(top, BorderLayout.NORTH);
        center.add(recentPanel, BorderLayout.CENTER);
        dashboard.add(center, BorderLayout.CENTER);

        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(MUTED);
        dashboard.add(statusLabel, BorderLayout.SOUTH);
        return dashboard;
    }

    private JPanel buildActivitiesPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240)),
                BorderFactory.createEmptyBorder(15, 17, 14, 17)));

        JLabel heading = new JLabel("Recent library activities");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 16));
        heading.setForeground(TEXT);

        JTable table = new JTable(activityModel);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setForeground(TEXT);
        table.setRowHeight(29);
        table.setFillsViewportHeight(true);
        table.setShowVerticalLines(false);
        table.setGridColor(new Color(235, 239, 244));
        table.setSelectionBackground(new Color(226, 239, 250));
        JTableHeader header = table.getTableHeader();
        header.setFont(new Font("Segoe UI", Font.BOLD, 12));
        header.setForeground(TEXT);
        header.setBackground(new Color(247, 249, 252));
        table.getColumnModel().getColumn(0).setPreferredWidth(120);
        table.getColumnModel().getColumn(1).setPreferredWidth(530);
        table.getColumnModel().getColumn(2).setPreferredWidth(160);

        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setBorder(BorderFactory.createLineBorder(new Color(235, 239, 244)));
        panel.add(heading, BorderLayout.NORTH);
        panel.add(scrollPane, BorderLayout.CENTER);
        return panel;
    }

    private void navigate(String page) {
        if ("Logout".equals(page)) {
            int choice = JOptionPane.showConfirmDialog(this,
                    "Are you sure you want to log out?",
                    "Confirm Logout", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (choice == JOptionPane.YES_OPTION) {
                dispose();
                LoginFrame loginFrame = new LoginFrame();
                loginFrame.setVisible(true);
            }
            return;
        }

        pageTitle.setText(page);
        selectedPage = page;
        navigationButtons.forEach((name, button) -> {
            boolean selected = name.equals(page);
            button.setBackground(selected ? NAVY_LIGHT : NAVY);
            button.setForeground(selected ? Color.WHITE : new Color(226, 234, 245));
            button.setFont(new Font("Segoe UI", selected ? Font.BOLD : Font.PLAIN, 13));
        });
        pageLayout.show(pageContainer, page);
        if (DASHBOARD_CARD.equals(page)) {
            refreshDashboard();
        } else if ("Book Management".equals(page)) {
            bookManagementPanel.refreshData();
        } else if ("Issue Book".equals(page)) {
            issueBookPanel.refreshData();
        } else if ("Return Book".equals(page)) {
            returnBookPanel.refreshData();
        } else if ("Fine Management".equals(page)) {
            fineManagementPanel.refreshData();
        } else if ("Reports".equals(page)) {
            reportsPanel.refreshData();
        }
    }

    private void refreshDashboard() {
        try {
            Statistics statistics = dashboardDAO.loadStatistics();
            statisticsGrid.removeAll();
            statisticsGrid.add(createStatisticCard("Total book titles",
                    NumberFormat.getIntegerInstance().format(statistics.totalTitles()), "\u25a6", BLUE));
            statisticsGrid.add(createStatisticCard("Total book copies",
                    NumberFormat.getIntegerInstance().format(statistics.totalCopies()), "\u25a3",
                    new Color(39, 132, 112)));
            statisticsGrid.add(createStatisticCard("Available books",
                    NumberFormat.getIntegerInstance().format(statistics.availableBooks()), "\u2713",
                    new Color(45, 145, 105)));
            statisticsGrid.add(createStatisticCard("Issued books",
                    NumberFormat.getIntegerInstance().format(statistics.issuedBooks()), "\u2197",
                    new Color(211, 135, 49)));
            statisticsGrid.add(createStatisticCard("Returned books",
                    NumberFormat.getIntegerInstance().format(statistics.returnedBooks()), "\u21a9",
                    new Color(111, 92, 175)));
            statisticsGrid.add(createStatisticCard("Registered members",
                    NumberFormat.getIntegerInstance().format(statistics.registeredMembers()), "\u2659",
                    new Color(49, 126, 173)));
            statisticsGrid.add(createStatisticCard("Overdue books",
                    NumberFormat.getIntegerInstance().format(statistics.overdueBooks()), "!",
                    new Color(194, 70, 70)));
            statisticsGrid.add(createStatisticCard("Outstanding fines",
                    NumberFormat.getCurrencyInstance().format(statistics.outstandingFines()), "$",
                    new Color(183, 117, 41)));
            statisticsGrid.revalidate();
            statisticsGrid.repaint();

            List<Activity> activities = dashboardDAO.loadRecentActivities(10);
            activityModel.setRowCount(0);
            for (Activity activity : activities) {
                activityModel.addRow(new Object[]{
                        activity.type(), activity.description(), activity.createdAt()
                });
            }
            statusLabel.setText("Statistics updated from the library database.");
        } catch (SQLException exception) {
            statusLabel.setText("Could not load dashboard data.");
            JOptionPane.showMessageDialog(this,
                    "Could not load dashboard data: " + exception.getMessage(),
                    "Database Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private JPanel createStatisticCard(String title, String value, String icon, Color accent) {
        JPanel card = new JPanel(new BorderLayout(9, 8));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0, accent),
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(new Color(226, 232, 240)),
                        BorderFactory.createEmptyBorder(13, 14, 13, 14))));
        card.setPreferredSize(new Dimension(170, 105));

        JLabel name = new JLabel(title);
        name.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        name.setForeground(MUTED);

        JLabel amount = new JLabel(value);
        amount.setFont(new Font("Segoe UI", Font.BOLD, 23));
        amount.setForeground(TEXT);

        JLabel symbol = new JLabel(icon, SwingConstants.CENTER);
        symbol.setFont(new Font("Segoe UI", Font.BOLD, 18));
        symbol.setForeground(accent);
        symbol.setPreferredSize(new Dimension(32, 32));
        symbol.setOpaque(true);
        symbol.setBackground(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 22));

        JPanel valuePanel = new JPanel(new BorderLayout());
        valuePanel.setOpaque(false);
        valuePanel.add(amount, BorderLayout.WEST);
        valuePanel.add(symbol, BorderLayout.EAST);

        card.add(name, BorderLayout.NORTH);
        card.add(valuePanel, BorderLayout.CENTER);
        return card;
    }
}
