package views;

import dao.ReportDAO.PageResult;
import dao.ReportDAO.ReportFilter;
import dao.ReportDAO.ReportType;
import services.CSVExporter;
import services.ReportService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/**
 * Searchable, paginated database reports with complete-result CSV export.
 */
@SuppressWarnings("serial")
public final class ReportsPanel extends JPanel {
    private static final Color BACKGROUND = new Color(243, 246, 250);
    private static final Color BLUE = new Color(55, 111, 160);
    private static final Color TEXT = new Color(35, 48, 69);
    private static final Color MUTED = new Color(112, 126, 145);
    private static final int PAGE_SIZE = 50;

    private final ReportService reportService = new ReportService();
    private final JComboBox<ReportType> reportType = new JComboBox<>(ReportType.values());
    private final JComboBox<String> statusFilter = new JComboBox<>();
    private final JTextField searchField = new JTextField();
    private final JTextField startDateField = new JTextField();
    private final JTextField endDateField = new JTextField();
    private final JLabel summaryLabel = new JLabel("Select a report and generate results.");
    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel pageLabel = new JLabel("Page 1 of 1");
    private final JButton generateButton = new JButton("Generate report");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton resetButton = new JButton("Reset filters");
    private final JButton exportButton = new JButton("Export complete CSV");
    private final JButton previousButton = new JButton("Previous");
    private final JButton nextButton = new JButton("Next");
    private final DefaultTableModel tableModel = new DefaultTableModel() {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);
    private List<String> currentHeaders = List.of();
    private int currentPage;
    private long totalRecords;
    private SwingWorker<PageResult, Void> loadWorker;
    private SwingWorker<Long, Void> exportWorker;

    public ReportsPanel() {
        super(new BorderLayout(0, 14));
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(22, 26, 22, 26));
        buildInterface();
        reportType.addActionListener(event -> updateFilterOptions());
        updateFilterOptions();
        loadPage();
    }

    private void buildInterface() {
        JPanel header = new JPanel(new BorderLayout(0, 12));
        header.setOpaque(false);
        JPanel titleArea = new JPanel(new BorderLayout(0, 5));
        titleArea.setOpaque(false);
        JLabel title = new JLabel("Library reports");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Generate searchable reports and export complete filtered results");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setForeground(MUTED);
        titleArea.add(title, BorderLayout.NORTH);
        titleArea.add(subtitle, BorderLayout.SOUTH);

        reportType.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusFilter.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        searchField.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        searchField.setToolTipText("Search by book title, member name/ID, or transaction ID");
        startDateField.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        startDateField.setToolTipText("Start date, YYYY-MM-DD");
        endDateField.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        endDateField.setToolTipText("End date, YYYY-MM-DD");
        searchField.addActionListener(event -> applyFilters());
        startDateField.setPreferredSize(new Dimension(115, 34));
        endDateField.setPreferredSize(new Dimension(115, 34));

        JPanel filterGrid = new JPanel(new GridLayout(2, 4, 8, 8));
        filterGrid.setOpaque(false);
        filterGrid.add(labeled("Report type", reportType));
        filterGrid.add(labeled("Status", statusFilter));
        filterGrid.add(labeled("Search", searchField));
        filterGrid.add(labeled("Start date (YYYY-MM-DD)", startDateField));
        filterGrid.add(labeled("End date (YYYY-MM-DD)", endDateField));
        styleButton(generateButton, true);
        styleButton(refreshButton, false);
        styleButton(resetButton, false);
        styleButton(exportButton, false);
        generateButton.addActionListener(event -> applyFilters());
        refreshButton.addActionListener(event -> loadPage());
        resetButton.addActionListener(event -> resetFilters());
        exportButton.addActionListener(event -> chooseExportDestination());
        JPanel actions = new JPanel(new GridLayout(1, 3, 8, 0));
        actions.setOpaque(false);
        actions.add(generateButton);
        actions.add(refreshButton);
        actions.add(resetButton);
        filterGrid.add(actions);

        JPanel topControls = new JPanel(new BorderLayout(0, 12));
        topControls.setOpaque(false);
        topControls.add(titleArea, BorderLayout.NORTH);
        topControls.add(filterGrid, BorderLayout.CENTER);
        summaryLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        summaryLabel.setForeground(BLUE);
        JPanel summaryRow = new JPanel(new BorderLayout());
        summaryRow.setOpaque(false);
        summaryRow.add(summaryLabel, BorderLayout.WEST);
        summaryRow.add(exportButton, BorderLayout.EAST);
        topControls.add(summaryRow, BorderLayout.SOUTH);
        header.add(topControls, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);

        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setForeground(TEXT);
        table.setRowHeight(28);
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(true);
        table.setShowVerticalLines(false);
        table.setGridColor(new Color(235, 239, 244));
        table.setSelectionBackground(new Color(226, 239, 250));
        table.setSelectionForeground(TEXT);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        JTableHeader tableHeader = table.getTableHeader();
        tableHeader.setFont(new Font("Segoe UI", Font.BOLD, 12));
        tableHeader.setForeground(TEXT);
        tableHeader.setBackground(new Color(247, 249, 252));
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(MUTED);
        JPanel paging = new JPanel(new GridLayout(1, 3, 8, 0));
        paging.setOpaque(false);
        styleButton(previousButton, false);
        styleButton(nextButton, false);
        previousButton.addActionListener(event -> {
            if (currentPage > 0) {
                currentPage--;
                loadPage();
            }
        });
        nextButton.addActionListener(event -> {
            if ((long) (currentPage + 1) * PAGE_SIZE < totalRecords) {
                currentPage++;
                loadPage();
            }
        });
        pageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        pageLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pageLabel.setForeground(TEXT);
        paging.add(previousButton);
        paging.add(pageLabel);
        paging.add(nextButton);
        footer.add(statusLabel, BorderLayout.CENTER);
        footer.add(paging, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
    }

    private JPanel labeled(String label, java.awt.Component component) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setOpaque(false);
        JLabel caption = new JLabel(label);
        caption.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        caption.setForeground(MUTED);
        panel.add(caption, BorderLayout.NORTH);
        panel.add(component, BorderLayout.CENTER);
        return panel;
    }

    private void styleButton(JButton button, boolean primary) {
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setForeground(primary ? Color.WHITE : TEXT);
        button.setBackground(primary ? BLUE : Color.WHITE);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(primary ? BLUE : new Color(210, 218, 228)),
                BorderFactory.createEmptyBorder(7, 10, 7, 10)));
        button.setFocusPainted(false);
        button.setOpaque(true);
    }

    private void updateFilterOptions() {
        ReportType selected = (ReportType) reportType.getSelectedItem();
        if (selected == null) {
            return;
        }
        currentPage = 0;
        String oldSelection = (String) statusFilter.getSelectedItem();
        statusFilter.removeAllItems();
        statusFilter.addItem("All statuses");
        List<String> statuses = switch (selected) {
            case CURRENTLY_ISSUED, OVERDUE_BOOKS -> List.of("ISSUE", "OVERDUE");
            case RETURNED_BOOKS -> List.of("RETURNED");
            case REGISTERED_MEMBERS, ACTIVE_INACTIVE_MEMBERS -> List.of("ACTIVE", "INACTIVE");
            case FINE_COLLECTION, OUTSTANDING_FINES -> List.of("UNPAID", "PARTIAL", "PAID");
            case LIBRARY_ACTIVITY -> List.of("BOOK_ISSUED", "BOOK_RETURNED", "FINE_PAYMENT",
                    "FINE_RATE_UPDATED", "BORROWING_PERIOD_UPDATED", "DATASET_IMPORT",
                    "REPORT_EXPORTED",
                    "BOOK_ADDED", "BOOK_UPDATED", "BOOK_DELETED", "MEMBER_REGISTERED",
                    "MEMBER_UPDATED", "MEMBER_ACTIVATED", "MEMBER_DEACTIVATED", "MEMBER_DELETED");
            default -> List.of();
        };
        for (String value : statuses) {
            statusFilter.addItem(value);
        }
        statusFilter.setSelectedItem(oldSelection != null && statuses.contains(oldSelection)
                ? oldSelection : "All statuses");
        boolean hasStatus = !statuses.isEmpty();
        statusFilter.setEnabled(hasStatus);
        boolean hasDates = switch (selected) {
            case BOOK_CATALOGUE, AVAILABLE_BOOKS -> false;
            default -> true;
        };
        startDateField.setEnabled(hasDates);
        endDateField.setEnabled(hasDates);
    }

    private void applyFilters() {
        currentPage = 0;
        loadPage();
    }

    private void resetFilters() {
        searchField.setText("");
        startDateField.setText("");
        endDateField.setText("");
        statusFilter.setSelectedIndex(0);
        currentPage = 0;
        loadPage();
    }

    public void refreshData() {
        loadPage();
    }

    private ReportFilter currentFilter() {
        ReportType type = (ReportType) reportType.getSelectedItem();
        String selectedStatus = (String) statusFilter.getSelectedItem();
        return new ReportFilter(type, searchField.getText().trim(),
                selectedStatus == null || "All statuses".equals(selectedStatus) ? "" : selectedStatus,
                startDateField.getText().trim(), endDateField.getText().trim());
    }

    private void loadPage() {
        if (loadWorker != null && !loadWorker.isDone()) {
            loadWorker.cancel(true);
        }
        ReportFilter filter;
        try {
            filter = currentFilter();
        } catch (IllegalArgumentException exception) {
            showError(exception.getMessage(), exception);
            return;
        }
        int requestedPage = currentPage;
        statusLabel.setText("Generating report...");
        generateButton.setEnabled(false);
        loadWorker = new SwingWorker<>() {
            @Override
            protected PageResult doInBackground() throws Exception {
                return reportService.loadPage(filter, requestedPage, PAGE_SIZE);
            }

            @Override
            protected void done() {
                generateButton.setEnabled(true);
                try {
                    if (isCancelled()) {
                        return;
                    }
                    display(get());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Report generation was interrupted.", exception);
                } catch (CancellationException ignored) {
                    // A newer report request replaced this query.
                } catch (ExecutionException exception) {
                    showError("Could not generate the report.", exception.getCause());
                }
            }
        };
        loadWorker.execute();
    }

    private void display(PageResult result) {
        currentHeaders = result.headers();
        tableModel.setDataVector(result.rows().stream()
                .map(row -> row.toArray()).toArray(Object[][]::new),
                result.headers().toArray());
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int width = result.headers().size() > 8 ? 170 : 190;
        for (int i = 0; i < table.getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(width);
        }
        totalRecords = result.totalRecords();
        int pages = Math.max(1, (int) Math.ceil(totalRecords / (double) PAGE_SIZE));
        pageLabel.setText("Page " + (currentPage + 1) + " of " + pages);
        previousButton.setEnabled(currentPage > 0);
        nextButton.setEnabled((long) (currentPage + 1) * PAGE_SIZE < totalRecords);
        exportButton.setEnabled(true);
        if (totalRecords == 0) {
            statusLabel.setText("No records match the selected report filters.");
        } else {
            statusLabel.setText("Showing " + result.rows().size() + " of "
                    + totalRecords + " matching record(s).");
        }
        String metric = result.summary().metricValue().isBlank() ? ""
                : "  |  " + result.summary().metricLabel() + ": ₹"
                + result.summary().metricValue();
        summaryLabel.setText("Matching records: " + result.summary().totalRecords() + metric);
    }

    private void chooseExportDestination() {
        if (currentHeaders.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Generate a report before exporting.",
                    "No report selected", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        ReportFilter filter;
        try {
            filter = currentFilter();
        } catch (IllegalArgumentException exception) {
            showError(exception.getMessage(), exception);
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export complete filtered report");
        chooser.setFileFilter(new FileNameExtensionFilter("CSV files (*.csv)", "csv"));
        chooser.setSelectedFile(Path.of(defaultFileName(filter.type())).toFile());
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            statusLabel.setText("CSV export cancelled.");
            return;
        }
        Path destination = chooser.getSelectedFile().toPath();
        if (!destination.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".csv")) {
            destination = destination.resolveSibling(destination.getFileName() + ".csv");
        }
        boolean overwrite = false;
        if (Files.exists(destination)) {
            int choice = JOptionPane.showConfirmDialog(this,
                    "The selected file already exists. Replace it?",
                    "Confirm overwrite", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (choice != JOptionPane.YES_OPTION) {
                statusLabel.setText("CSV export cancelled.");
                return;
            }
            overwrite = true;
        }
        startExport(destination, overwrite, filter, reportService.headers(filter.type()));
    }

    private String defaultFileName(ReportType type) {
        String slug = type.toString().toLowerCase(java.util.Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        return slug + "_" + LocalDate.now() + ".csv";
    }

    private void startExport(Path destination, boolean overwrite, ReportFilter filter,
                             List<String> headers) {
        exportButton.setEnabled(false);
        statusLabel.setText("Exporting all matching report records...");
        exportWorker = new SwingWorker<>() {
            @Override
            protected Long doInBackground() throws Exception {
                return CSVExporter.export(destination, overwrite, headers, filter, reportService);
            }

            @Override
            protected void done() {
                exportButton.setEnabled(true);
                try {
                    long exported = get();
                    statusLabel.setText("Exported " + exported + " record(s).");
                    JOptionPane.showMessageDialog(ReportsPanel.this,
                            "Exported " + exported + " complete filtered record(s) to:\n"
                                    + destination.toAbsolutePath(),
                            "CSV export complete", JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("CSV export was interrupted.", exception);
                } catch (ExecutionException exception) {
                    showError("CSV export failed.", exception.getCause());
                }
            }
        };
        exportWorker.execute();
    }

    private void showError(String message, Throwable cause) {
        statusLabel.setText(message);
        String detail = cause == null || cause.getMessage() == null
                ? message : cause.getMessage();
        JOptionPane.showMessageDialog(this, detail, "Reports error", JOptionPane.ERROR_MESSAGE);
    }
}
