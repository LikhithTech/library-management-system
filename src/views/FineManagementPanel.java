package views;

import dao.FineDAO;
import dao.FineDAO.PageResult;
import dao.FineDAO.Summary;
import models.Fine;
import services.FineService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/**
 * Paginated fine ledger with payment processing and configurable future fine rates.
 */
@SuppressWarnings("serial")
public final class FineManagementPanel extends JPanel {
    private static final Color BACKGROUND = new Color(243, 246, 250);
    private static final Color BLUE = new Color(55, 111, 160);
    private static final Color TEXT = new Color(35, 48, 69);
    private static final Color MUTED = new Color(112, 126, 145);
    private static final int PAGE_SIZE = 50;

    private final FineService fineService = new FineService();
    private final Runnable onChange;
    private final JTextField searchField = new JTextField();
    private final JTextField rateField = new JTextField(8);
    private final JComboBox<String> statusFilter =
            new JComboBox<>(new String[]{"All statuses", "UNPAID", "PARTIALLY PAID", "PAID"});
    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel pageLabel = new JLabel("Page 1 of 1");
    private final JLabel totalFinesLabel = new JLabel("₹0.00");
    private final JLabel collectedLabel = new JLabel("₹0.00");
    private final JLabel outstandingLabel = new JLabel("₹0.00");
    private final JButton searchButton = new JButton("Search");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton clearButton = new JButton("Clear search");
    private final JButton payButton = new JButton("Record payment");
    private final JButton historyButton = new JButton("Payment history");
    private final JButton previousButton = new JButton("Previous");
    private final JButton nextButton = new JButton("Next");
    private final DefaultTableModel tableModel = new DefaultTableModel(new Object[]{
            "Fine ID", "Transaction ID", "Member ID", "Member name", "Book title",
            "Overdue days", "Total fine", "Paid", "Outstanding", "Status", "Payment date"
    }, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);
    private int currentPage;
    private long totalRecords;
    private List<Fine> currentFines = List.of();
    private SwingWorker<LoadResult, Void> loadWorker;

    public FineManagementPanel(Runnable onChange) {
        super(new BorderLayout(0, 14));
        this.onChange = onChange;
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(22, 26, 22, 26));
        buildInterface();
        loadPage();
    }

    private void buildInterface() {
        JPanel header = new JPanel(new BorderLayout(0, 14));
        header.setOpaque(false);
        JPanel titleArea = new JPanel(new BorderLayout(0, 5));
        titleArea.setOpaque(false);
        JLabel title = new JLabel("Fine management");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Review balances, record payments, and view payment history");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setForeground(MUTED);
        titleArea.add(title, BorderLayout.NORTH);
        titleArea.add(subtitle, BorderLayout.SOUTH);

        JPanel summaries = new JPanel(new GridLayout(1, 3, 12, 0));
        summaries.setOpaque(false);
        summaries.add(summaryCard("Total fines", totalFinesLabel));
        summaries.add(summaryCard("Collected", collectedLabel));
        summaries.add(summaryCard("Outstanding", outstandingLabel));

        JPanel ratePanel = new JPanel(new GridLayout(1, 3, 8, 0));
        ratePanel.setOpaque(false);
        JLabel rateLabel = new JLabel("Fine per overdue day (₹)");
        rateLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        rateLabel.setForeground(TEXT);
        rateField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        JButton saveRateButton = new JButton("Save rate");
        styleButton(saveRateButton, false);
        saveRateButton.addActionListener(event -> saveFineRate());
        ratePanel.add(rateLabel);
        ratePanel.add(rateField);
        ratePanel.add(saveRateButton);

        JPanel heading = new JPanel(new BorderLayout(0, 13));
        heading.setOpaque(false);
        heading.add(titleArea, BorderLayout.NORTH);
        heading.add(summaries, BorderLayout.CENTER);
        heading.add(ratePanel, BorderLayout.SOUTH);
        header.add(heading, BorderLayout.CENTER);

        JPanel searchBar = new JPanel(new BorderLayout(8, 0));
        searchBar.setOpaque(false);
        searchField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        searchField.setPreferredSize(new Dimension(180, 36));
        searchField.setToolTipText("Search by member ID/name, transaction ID, or book title");
        searchField.addActionListener(event -> applySearch());
        statusFilter.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        searchBar.add(searchField, BorderLayout.CENTER);
        searchBar.add(statusFilter, BorderLayout.WEST);
        JPanel searchActions = new JPanel(new GridLayout(1, 3, 8, 0));
        searchActions.setOpaque(false);
        styleButton(searchButton, true);
        styleButton(refreshButton, false);
        styleButton(clearButton, false);
        searchButton.addActionListener(event -> applySearch());
        refreshButton.addActionListener(event -> loadPage());
        clearButton.addActionListener(event -> {
            searchField.setText("");
            statusFilter.setSelectedIndex(0);
            currentPage = 0;
            loadPage();
        });
        searchActions.add(searchButton);
        searchActions.add(refreshButton);
        searchActions.add(clearButton);
        searchBar.add(searchActions, BorderLayout.EAST);

        JPanel topControls = new JPanel(new BorderLayout(0, 12));
        topControls.setOpaque(false);
        topControls.add(header, BorderLayout.NORTH);
        topControls.add(searchBar, BorderLayout.SOUTH);
        add(topControls, BorderLayout.NORTH);

        table.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        table.setForeground(TEXT);
        table.setRowHeight(29);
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
        int[] widths = {65, 285, 250, 150, 260, 100, 105, 105, 115, 145, 105};
        for (int column = 0; column < widths.length; column++) {
            table.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                boolean selected = table.getSelectedRow() >= 0;
                payButton.setEnabled(selected
                        && selectedFine() != null
                        && selectedFine().outstandingBalance().signum() > 0);
                historyButton.setEnabled(selected);
            }
        });
        payButton.setEnabled(false);
        historyButton.setEnabled(false);
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(MUTED);
        JPanel actions = new JPanel(new GridLayout(1, 5, 8, 0));
        actions.setOpaque(false);
        styleButton(payButton, true);
        styleButton(historyButton, false);
        styleButton(previousButton, false);
        styleButton(nextButton, false);
        payButton.addActionListener(event -> beginPayment());
        historyButton.addActionListener(event -> showPaymentHistory());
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
        actions.add(payButton);
        actions.add(historyButton);
        actions.add(previousButton);
        actions.add(pageLabel);
        actions.add(nextButton);
        footer.add(statusLabel, BorderLayout.CENTER);
        footer.add(actions, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
    }

    private JPanel summaryCard(String title, JLabel amount) {
        JPanel card = new JPanel(new BorderLayout(0, 4));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240)),
                BorderFactory.createEmptyBorder(10, 13, 10, 13)));
        JLabel label = new JLabel(title);
        label.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        label.setForeground(MUTED);
        amount.setFont(new Font("Segoe UI", Font.BOLD, 17));
        amount.setForeground(BLUE);
        card.add(label, BorderLayout.NORTH);
        card.add(amount, BorderLayout.CENTER);
        return card;
    }

    private void styleButton(JButton button, boolean primary) {
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setForeground(primary ? Color.WHITE : TEXT);
        button.setBackground(primary ? BLUE : Color.WHITE);
        button.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(primary ? BLUE : new Color(210, 218, 228)),
                BorderFactory.createEmptyBorder(8, 11, 8, 11)));
        button.setFocusPainted(false);
        button.setOpaque(true);
    }

    private void applySearch() {
        currentPage = 0;
        loadPage();
    }

    public void refreshData() {
        currentPage = 0;
        loadPage();
    }

    private void loadPage() {
        if (loadWorker != null && !loadWorker.isDone()) {
            loadWorker.cancel(true);
        }
        String query = searchField.getText().trim();
        String selectedStatus = (String) statusFilter.getSelectedItem();
        String status = selectedStatus == null || "All statuses".equals(selectedStatus)
                ? "" : selectedStatus;
        int requestedPage = currentPage;
        statusLabel.setText("Loading fine records...");
        loadWorker = new SwingWorker<>() {
            @Override
            protected LoadResult doInBackground() throws Exception {
                PageResult result = fineService.searchFines(query, status, requestedPage, PAGE_SIZE);
                return new LoadResult(result, fineService.getFineSummary(),
                        fineService.getFinePerDayAmount());
            }

            @Override
            protected void done() {
                try {
                    LoadResult result = get();
                    if (isCancelled()) {
                        return;
                    }
                    displayPage(result.page());
                    displaySummary(result.summary());
                    rateField.setText(result.finePerDay().toPlainString());
                    statusLabel.setText(result.page().totalFines() + " fine record(s)");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Loading fine records was interrupted.", exception);
                } catch (CancellationException ignored) {
                    // A newer page request replaced this load.
                } catch (ExecutionException exception) {
                    showError("Could not load fine records.", exception.getCause());
                }
            }
        };
        loadWorker.execute();
    }

    private void displayPage(PageResult page) {
        tableModel.setRowCount(0);
        currentFines = page.fines();
        NumberFormat currency = currencyFormat();
        for (Fine fine : page.fines()) {
            tableModel.addRow(new Object[]{
                    fine.fineId(), fine.transactionId(), fine.memberId(), fine.memberName(),
                    fine.bookTitle(), fine.overdueDays(), currency.format(fine.totalFine()),
                    currency.format(fine.paidAmount()), currency.format(fine.outstandingBalance()),
                    fine.paymentStatus(), fine.paymentDate() == null ? "—" : fine.paymentDate()
            });
        }
        totalRecords = page.totalFines();
        int pages = Math.max(1, (int) Math.ceil(totalRecords / (double) PAGE_SIZE));
        pageLabel.setText("Page " + (currentPage + 1) + " of " + pages);
        previousButton.setEnabled(currentPage > 0);
        nextButton.setEnabled((long) (currentPage + 1) * PAGE_SIZE < totalRecords);
        payButton.setEnabled(false);
        historyButton.setEnabled(false);
    }

    private void displaySummary(Summary summary) {
        NumberFormat currency = currencyFormat();
        totalFinesLabel.setText(currency.format(summary.totalFines()));
        collectedLabel.setText(currency.format(summary.collectedFines()));
        outstandingLabel.setText(currency.format(summary.outstandingFines()));
    }

    private void beginPayment() {
        Fine selected = selectedFine();
        if (selected == null) {
            return;
        }
        String input = JOptionPane.showInputDialog(this,
                "Outstanding balance: " + currencyFormat().format(selected.outstandingBalance())
                        + "\nEnter payment amount (₹):",
                "Record fine payment", JOptionPane.PLAIN_MESSAGE);
        if (input == null) {
            return;
        }
        final BigDecimal amount;
        try {
            amount = new BigDecimal(input.trim());
            FineDAO.toCents(amount);
            if (amount.signum() <= 0) {
                throw new IllegalArgumentException("Payment amount must be greater than ₹0.00.");
            }
            if (amount.compareTo(selected.outstandingBalance()) > 0) {
                throw new IllegalArgumentException("Payment cannot exceed the outstanding balance.");
            }
        } catch (IllegalArgumentException exception) {
            JOptionPane.showMessageDialog(this, exception.getMessage(),
                    "Invalid payment amount", JOptionPane.ERROR_MESSAGE);
            return;
        }

        int confirm = JOptionPane.showConfirmDialog(this,
                "Confirm payment of " + currencyFormat().format(amount) + " for "
                        + selected.transactionId() + "?\nMember: " + selected.memberName(),
                "Confirm payment", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        payButton.setEnabled(false);
        String requestKey = UUID.randomUUID().toString();
        new SwingWorker<FineDAO.PaymentResult, Void>() {
            @Override
            protected FineDAO.PaymentResult doInBackground() throws Exception {
                return fineService.recordPayment(selected.fineId(), amount, requestKey);
            }

            @Override
            protected void done() {
                try {
                    FineDAO.PaymentResult payment = get();
                    JOptionPane.showMessageDialog(FineManagementPanel.this,
                            "Payment recorded successfully.\nReference: "
                                    + payment.paymentReference(),
                            "Payment recorded", JOptionPane.INFORMATION_MESSAGE);
                    loadPage();
                    onChange.run();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Payment processing was interrupted.", exception);
                } catch (ExecutionException exception) {
                    payButton.setEnabled(table.getSelectedRow() >= 0);
                    showError("Payment could not be recorded.", exception.getCause());
                }
            }
        }.execute();
    }

    private void showPaymentHistory() {
        Fine selected = selectedFine();
        if (selected == null) {
            return;
        }
        historyButton.setEnabled(false);
        new SwingWorker<List<FineDAO.Payment>, Void>() {
            @Override
            protected List<FineDAO.Payment> doInBackground() throws Exception {
                return fineService.getPaymentHistory(selected.fineId());
            }

            @Override
            protected void done() {
                historyButton.setEnabled(table.getSelectedRow() >= 0);
                try {
                    List<FineDAO.Payment> payments = get();
                    StringBuilder content = new StringBuilder("Payments for ")
                            .append(selected.transactionId()).append(":\n\n");
                    if (payments.isEmpty()) {
                        content.append("No payments have been recorded.");
                    } else {
                        for (FineDAO.Payment payment : payments) {
                            content.append(payment.paymentDate()).append("  |  ")
                                    .append(currencyFormat().format(payment.amount()))
                                    .append("  |  ").append(payment.paymentReference()).append('\n');
                        }
                    }
                    JOptionPane.showMessageDialog(FineManagementPanel.this, content.toString(),
                            "Payment history", JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Loading payment history was interrupted.", exception);
                } catch (ExecutionException exception) {
                    showError("Could not load payment history.", exception.getCause());
                }
            }
        }.execute();
    }

    private void saveFineRate() {
        final BigDecimal rate;
        try {
            rate = new BigDecimal(rateField.getText().trim());
            FineDAO.toCents(rate);
        } catch (IllegalArgumentException exception) {
            JOptionPane.showMessageDialog(this,
                    "Enter a non-negative rate with no more than two decimal places.",
                    "Invalid fine rate", JOptionPane.ERROR_MESSAGE);
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "Set the fine rate to " + currencyFormat().format(rate)
                        + " per overdue day?\nThis only affects fines calculated for future returns.",
                "Confirm fine rate", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                fineService.setFinePerDayAmount(rate);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    statusLabel.setText("Fine rate updated.");
                    JOptionPane.showMessageDialog(FineManagementPanel.this,
                            "Fine rate updated. Existing fines were not changed.",
                            "Rate updated", JOptionPane.INFORMATION_MESSAGE);
                    loadPage();
                    onChange.run();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Saving the fine rate was interrupted.", exception);
                } catch (ExecutionException exception) {
                    showError("Fine rate could not be saved.", exception.getCause());
                }
            }
        }.execute();
    }

    private Fine selectedFine() {
        int selectedRow = table.getSelectedRow();
        if (selectedRow < 0) {
            return null;
        }
        int row = table.convertRowIndexToModel(selectedRow);
        return currentFines.get(row);
    }

    private NumberFormat currencyFormat() {
        return NumberFormat.getCurrencyInstance(java.util.Locale.forLanguageTag("en-IN"));
    }

    private void showError(String message, Throwable cause) {
        statusLabel.setText(message);
        String details = cause == null || cause.getMessage() == null ? message : cause.getMessage();
        JOptionPane.showMessageDialog(this, details, "Fine management error", JOptionPane.ERROR_MESSAGE);
    }

    private record LoadResult(PageResult page, Summary summary, BigDecimal finePerDay) {
    }
}
