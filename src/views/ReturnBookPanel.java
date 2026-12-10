package views;

import dao.TransactionDAO;
import dao.TransactionDAO.PageResult;
import models.Transaction;
import models.Transaction.ReturnResult;
import services.FineService;

import javax.swing.BorderFactory;
import javax.swing.JButton;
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
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/**
 * Lists active loans and processes book returns with an overdue-fine preview.
 */
@SuppressWarnings("serial")
public final class ReturnBookPanel extends JPanel {
    private static final Color BACKGROUND = new Color(243, 246, 250);
    private static final Color BLUE = new Color(55, 111, 160);
    private static final Color TEXT = new Color(35, 48, 69);
    private static final Color MUTED = new Color(112, 126, 145);
    private static final int PAGE_SIZE = 50;

    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final FineService fineService = new FineService();
    private final Runnable onReturnCompleted;
    private final JTextField searchField = new JTextField();
    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel pageLabel = new JLabel("Page 1 of 1");
    private final JButton searchButton = new JButton("Search");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton clearButton = new JButton("Clear search");
    private final JButton returnButton = new JButton("Return selected book");
    private final JButton previousButton = new JButton("Previous");
    private final JButton nextButton = new JButton("Next");
    private final DefaultTableModel tableModel = new DefaultTableModel(new Object[]{
            "Transaction ID", "Book ID", "Book title", "ISBN", "Member ID",
            "Member name", "Issue date", "Due date", "Status"
    }, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);
    private int currentPage;
    private long totalTransactions;
    private SwingWorker<PageResult, Void> loadWorker;

    public ReturnBookPanel(Runnable onReturnCompleted) {
        super(new BorderLayout(0, 14));
        this.onReturnCompleted = onReturnCompleted;
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(22, 26, 22, 26));
        buildInterface();
        loadPage();
    }

    private void buildInterface() {
        JPanel header = new JPanel(new BorderLayout(0, 5));
        header.setOpaque(false);
        JLabel title = new JLabel("Return a book");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Review current loans, overdue days, and any return fine");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setForeground(MUTED);
        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);

        JPanel searchBar = new JPanel(new BorderLayout(8, 0));
        searchBar.setOpaque(false);
        searchField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        searchField.setPreferredSize(new Dimension(200, 38));
        searchField.setToolTipText(
                "Search transaction ID, member ID/name, book title, or ISBN");
        searchField.addActionListener(event -> applySearch());
        searchBar.add(searchField, BorderLayout.CENTER);

        JPanel searchActions = new JPanel(new GridLayout(1, 3, 8, 0));
        searchActions.setOpaque(false);
        styleButton(searchButton, true);
        styleButton(refreshButton, false);
        styleButton(clearButton, false);
        searchButton.addActionListener(event -> applySearch());
        refreshButton.addActionListener(event -> loadPage());
        clearButton.addActionListener(event -> {
            searchField.setText("");
            currentPage = 0;
            loadPage();
        });
        searchActions.add(searchButton);
        searchActions.add(refreshButton);
        searchActions.add(clearButton);
        searchBar.add(searchActions, BorderLayout.EAST);

        JPanel topControls = new JPanel(new BorderLayout(0, 14));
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
        int[] widths = {290, 70, 260, 115, 290, 170, 105, 105, 90};
        for (int column = 0; column < widths.length; column++) {
            table.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                returnButton.setEnabled(table.getSelectedRow() >= 0);
            }
        });
        returnButton.setEnabled(false);
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(MUTED);

        JPanel controls = new JPanel(new GridLayout(1, 4, 8, 0));
        controls.setOpaque(false);
        styleButton(returnButton, true);
        styleButton(previousButton, false);
        styleButton(nextButton, false);
        returnButton.addActionListener(event -> previewAndConfirmReturn());
        previousButton.addActionListener(event -> {
            if (currentPage > 0) {
                currentPage--;
                loadPage();
            }
        });
        nextButton.addActionListener(event -> {
            if ((long) (currentPage + 1) * PAGE_SIZE < totalTransactions) {
                currentPage++;
                loadPage();
            }
        });
        pageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        pageLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pageLabel.setForeground(TEXT);
        controls.add(returnButton);
        controls.add(previousButton);
        controls.add(pageLabel);
        controls.add(nextButton);
        footer.add(statusLabel, BorderLayout.CENTER);
        footer.add(controls, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
    }

    private void styleButton(JButton button, boolean primary) {
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setPreferredSize(new Dimension(primary ? 175 : 120, 37));
        button.setFocusPainted(false);
        button.setOpaque(true);
        if (primary) {
            button.setForeground(Color.WHITE);
            button.setBackground(BLUE);
            button.setBorderPainted(false);
        } else {
            button.setForeground(TEXT);
            button.setBackground(Color.WHITE);
            button.setBorder(BorderFactory.createLineBorder(new Color(203, 213, 225)));
        }
    }

    public void refreshData() {
        currentPage = 0;
        loadPage();
    }

    private void applySearch() {
        currentPage = 0;
        loadPage();
    }

    private void loadPage() {
        if (loadWorker != null && !loadWorker.isDone()) {
            loadWorker.cancel(true);
        }
        int requestedPage = currentPage;
        String query = searchField.getText().trim();
        setLoading(true);
        statusLabel.setText("Loading current issues...");

        loadWorker = new SwingWorker<>() {
            @Override
            protected PageResult doInBackground() throws Exception {
                return transactionDAO.searchActiveIssues(query, requestedPage, PAGE_SIZE);
            }

            @Override
            protected void done() {
                try {
                    PageResult result = get();
                    if (requestedPage != currentPage) {
                        return;
                    }
                    totalTransactions = result.totalTransactions();
                    tableModel.setRowCount(0);
                    for (Transaction transaction : result.transactions()) {
                        tableModel.addRow(new Object[]{
                                transaction.transactionId(), transaction.bookId(),
                                transaction.bookTitle(), transaction.isbn(),
                                transaction.memberId(), transaction.memberName(),
                                transaction.issueDate(), transaction.dueDate(),
                                transaction.status()
                        });
                    }
                    int pageCount = Math.max(1,
                            (int) ((totalTransactions + PAGE_SIZE - 1) / PAGE_SIZE));
                    pageLabel.setText("Page " + (currentPage + 1) + " of " + pageCount);
                    statusLabel.setForeground(MUTED);
                    statusLabel.setText("Showing " + result.transactions().size() + " of "
                            + totalTransactions + " active loans.");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException exception) {
                    showError("Could not load active loans: " + rootMessage(exception));
                } catch (CancellationException ignored) {
                    // A newer refresh or search replaced this request.
                } finally {
                    if (loadWorker == this) {
                        setLoading(false);
                    }
                }
            }
        };
        loadWorker.execute();
    }

    private void previewAndConfirmReturn() {
        String transactionId = selectedTransactionId();
        if (transactionId == null) {
            return;
        }
        setLoading(true);
        new SwingWorker<ReturnResult, Void>() {
            @Override
            protected ReturnResult doInBackground() throws Exception {
                return fineService.previewReturn(transactionId);
            }

            @Override
            protected void done() {
                try {
                    ReturnResult preview = get();
                    setLoading(false);
                    Transaction transaction = preview.transaction();
                    String message = "Return this book?\n\n"
                            + "Transaction: " + transaction.transactionId() + "\n"
                            + "Book: " + transaction.bookTitle() + "\n"
                            + "Member: " + transaction.memberName() + " ("
                            + transaction.memberId() + ")\n"
                            + "Issue date: " + transaction.issueDate() + "\n"
                            + "Due date: " + transaction.dueDate() + "\n"
                            + "Return date: " + preview.returnDate() + "\n"
                            + "Overdue days: " + preview.overdueDays() + "\n"
                            + "Fine rate: ₹" + formatMoney(preview.finePerDay()) + " per day\n"
                            + "Fine due: ₹" + formatMoney(preview.fineAmount());
                    int answer = JOptionPane.showConfirmDialog(ReturnBookPanel.this,
                            message, "Confirm book return",
                            JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
                    if (answer == JOptionPane.YES_OPTION) {
                        processReturn(transactionId);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    setLoading(false);
                    showError("Return preview was interrupted.");
                } catch (ExecutionException exception) {
                    setLoading(false);
                    showError("Could not prepare return: " + rootMessage(exception));
                }
            }
        }.execute();
    }

    private void processReturn(String transactionId) {
        setLoading(true);
        statusLabel.setText("Processing return...");
        new SwingWorker<ReturnResult, Void>() {
            @Override
            protected ReturnResult doInBackground() throws Exception {
                return fineService.returnBook(transactionId);
            }

            @Override
            protected void done() {
                try {
                    ReturnResult result = get();
                    statusLabel.setForeground(new Color(21, 128, 61));
                    statusLabel.setText("Book returned successfully.");
                    currentPage = 0;
                    onReturnCompleted.run();
                    loadPage();
                    String message = "Book returned successfully.\n"
                            + "Transaction: " + result.transaction().transactionId() + "\n"
                            + "Return date: " + result.returnDate() + "\n"
                            + "Overdue days: " + result.overdueDays() + "\n"
                            + "Fine assessed: ₹" + formatMoney(result.fineAmount());
                    JOptionPane.showMessageDialog(ReturnBookPanel.this, message,
                            "Book Returned", JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Return processing was interrupted.");
                    setLoading(false);
                } catch (ExecutionException exception) {
                    showError(rootMessage(exception));
                    setLoading(false);
                }
            }
        }.execute();
    }

    private String selectedTransactionId() {
        int selectedViewRow = table.getSelectedRow();
        if (selectedViewRow < 0) {
            showError("Select an active loan first.");
            return null;
        }
        int modelRow = table.convertRowIndexToModel(selectedViewRow);
        return (String) tableModel.getValueAt(modelRow, 0);
    }

    private void setLoading(boolean loading) {
        searchButton.setEnabled(!loading);
        refreshButton.setEnabled(!loading);
        clearButton.setEnabled(!loading);
        if (loading) {
            returnButton.setEnabled(false);
            previousButton.setEnabled(false);
            nextButton.setEnabled(false);
        } else {
            returnButton.setEnabled(table.getSelectedRow() >= 0);
            previousButton.setEnabled(currentPage > 0);
            nextButton.setEnabled((long) (currentPage + 1) * PAGE_SIZE < totalTransactions);
        }
    }

    private void showError(String message) {
        statusLabel.setForeground(new Color(185, 28, 28));
        statusLabel.setText(message);
        JOptionPane.showMessageDialog(this, message, "Book Return Error",
                JOptionPane.ERROR_MESSAGE);
    }

    private String rootMessage(Exception exception) {
        Throwable cause = exception.getCause();
        return cause == null || cause.getMessage() == null
                ? exception.getMessage() : cause.getMessage();
    }

    private String formatMoney(double amount) {
        return String.format(java.util.Locale.ROOT, "%.2f", amount);
    }
}
