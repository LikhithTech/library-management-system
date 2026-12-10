package views;

import dao.BookDAO;
import dao.MemberDAO;
import dao.TransactionDAO;
import dao.TransactionDAO.PageResult;
import models.Book;
import models.Member;
import models.Transaction;
import services.LibraryService;
import services.LibraryService.DateWindow;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/**
 * Selects members and books, creates loans, and displays current issues.
 */
@SuppressWarnings("serial")
public final class IssueBookPanel extends JPanel {
    private static final Color BACKGROUND = new Color(243, 246, 250);
    private static final Color BLUE = new Color(55, 111, 160);
    private static final Color TEXT = new Color(35, 48, 69);
    private static final Color MUTED = new Color(112, 126, 145);
    private static final int PAGE_SIZE = 50;

    private final MemberDAO memberDAO = new MemberDAO();
    private final BookDAO bookDAO = new BookDAO();
    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final LibraryService libraryService = new LibraryService();
    private final Runnable onIssueCompleted;
    private final JTextField memberSearch = new JTextField();
    private final JTextField bookSearch = new JTextField();
    private final JTextField issueSearch = new JTextField();
    private final JLabel memberDetails = new JLabel("No member selected");
    private final JLabel bookDetails = new JLabel("No book selected");
    private final JLabel periodLabel = new JLabel("Borrowing period");
    private final JLabel issueStatus = new JLabel(" ");
    private final JLabel pageLabel = new JLabel("Page 1 of 1");
    private final JSpinner borrowingDays = new JSpinner(
            new SpinnerNumberModel(14, 1, 365, 1));
    private final JButton selectMemberButton = new JButton("Find member");
    private final JButton selectBookButton = new JButton("Find book");
    private final JButton savePeriodButton = new JButton("Save period");
    private final JButton issueButton = new JButton("Issue selected book");
    private final JButton searchButton = new JButton("Search");
    private final JButton refreshButton = new JButton("Refresh");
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
    private final JTable issueTable = new JTable(tableModel);
    private Member selectedMember;
    private Book selectedBook;
    private int currentPage;
    private long totalTransactions;
    private SwingWorker<PageResult, Void> loadWorker;

    public IssueBookPanel(Runnable onIssueCompleted) {
        super(new BorderLayout(0, 14));
        this.onIssueCompleted = onIssueCompleted;
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        buildInterface();
        loadBorrowingPeriod();
        loadPage();
    }

    private void buildInterface() {
        JPanel header = new JPanel(new BorderLayout(0, 5));
        header.setOpaque(false);
        JLabel title = new JLabel("Issue a book");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Select an active member and an available catalogue title");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setForeground(MUTED);
        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);

        JPanel chooseMember = buildSelectionCard("Member", memberSearch,
                "Search member ID, name, department, email, or phone", selectMemberButton, memberDetails);
        JPanel chooseBook = buildSelectionCard("Book", bookSearch,
                "Search title, author, ISBN, or book ID", selectBookButton, bookDetails);
        selectMemberButton.addActionListener(event -> chooseMember());
        memberSearch.addActionListener(event -> chooseMember());
        selectBookButton.addActionListener(event -> chooseBook());
        bookSearch.addActionListener(event -> chooseBook());

        JPanel periodControls = new JPanel(new GridBagLayout());
        periodControls.setBackground(Color.WHITE);
        periodControls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240)),
                BorderFactory.createEmptyBorder(12, 14, 12, 14)));
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.insets = new Insets(3, 5, 3, 5);
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.anchor = GridBagConstraints.WEST;
        periodLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        periodLabel.setForeground(TEXT);
        periodControls.add(periodLabel, constraints);
        constraints.gridx = 1;
        borrowingDays.setPreferredSize(new Dimension(75, 30));
        periodControls.add(borrowingDays, constraints);
        constraints.gridx = 2;
        periodControls.add(new JLabel("days"), constraints);
        constraints.gridx = 3;
        styleButton(savePeriodButton, false);
        savePeriodButton.addActionListener(event -> saveBorrowingPeriod());
        periodControls.add(savePeriodButton, constraints);

        JPanel chooser = new JPanel(new GridLayout(1, 2, 12, 0));
        chooser.setOpaque(false);
        chooser.add(chooseMember);
        chooser.add(chooseBook);

        JPanel issueActions = new JPanel(new BorderLayout(12, 0));
        issueActions.setOpaque(false);
        issueStatus.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        issueStatus.setForeground(MUTED);
        styleButton(issueButton, true);
        issueButton.setPreferredSize(new Dimension(205, 38));
        issueButton.addActionListener(event -> confirmAndIssue());
        issueActions.add(issueStatus, BorderLayout.CENTER);
        issueActions.add(issueButton, BorderLayout.EAST);

        JPanel topControls = new JPanel(new BorderLayout(0, 10));
        topControls.setOpaque(false);
        topControls.add(chooser, BorderLayout.NORTH);
        JPanel lower = new JPanel(new BorderLayout(0, 9));
        lower.setOpaque(false);
        lower.add(periodControls, BorderLayout.NORTH);
        lower.add(issueActions, BorderLayout.SOUTH);
        topControls.add(lower, BorderLayout.SOUTH);

        JPanel top = new JPanel(new BorderLayout(0, 14));
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(topControls, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

        issueTable.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        issueTable.setForeground(TEXT);
        issueTable.setRowHeight(28);
        issueTable.setFillsViewportHeight(true);
        issueTable.setAutoCreateRowSorter(true);
        issueTable.setShowVerticalLines(false);
        issueTable.setGridColor(new Color(235, 239, 244));
        issueTable.setSelectionBackground(new Color(226, 239, 250));
        issueTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        JTableHeader tableHeader = issueTable.getTableHeader();
        tableHeader.setFont(new Font("Segoe UI", Font.BOLD, 12));
        tableHeader.setForeground(TEXT);
        tableHeader.setBackground(new Color(247, 249, 252));
        int[] widths = {290, 70, 260, 115, 290, 170, 105, 105, 90};
        for (int column = 0; column < widths.length; column++) {
            issueTable.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        add(new JScrollPane(issueTable), BorderLayout.CENTER);

        JPanel searchBar = new JPanel(new BorderLayout(8, 0));
        searchBar.setOpaque(false);
        issueSearch.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        issueSearch.setToolTipText("Search transaction, member, or book");
        issueSearch.addActionListener(event -> applySearch());
        searchBar.add(issueSearch, BorderLayout.CENTER);
        JPanel controls = new JPanel(new GridLayout(1, 2, 8, 0));
        controls.setOpaque(false);
        styleButton(searchButton, true);
        styleButton(refreshButton, false);
        searchButton.addActionListener(event -> applySearch());
        refreshButton.addActionListener(event -> loadPage());
        controls.add(searchButton);
        controls.add(refreshButton);
        searchBar.add(controls, BorderLayout.EAST);

        JPanel pagination = new JPanel(new GridLayout(1, 3, 8, 0));
        pagination.setOpaque(false);
        styleButton(previousButton, false);
        styleButton(nextButton, false);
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
        pagination.add(previousButton);
        pagination.add(pageLabel);
        pagination.add(nextButton);

        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);
        footer.add(searchBar, BorderLayout.CENTER);
        footer.add(pagination, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
    }

    private JPanel buildSelectionCard(String heading, JTextField input, String hint,
                                      JButton selectButton, JLabel details) {
        JPanel card = new JPanel(new BorderLayout(0, 7));
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240)),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));

        JLabel title = new JLabel(heading);
        title.setFont(new Font("Segoe UI", Font.BOLD, 13));
        title.setForeground(TEXT);
        input.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        input.setToolTipText(hint);
        JPanel inputRow = new JPanel(new BorderLayout(7, 0));
        inputRow.setOpaque(false);
        inputRow.add(input, BorderLayout.CENTER);
        styleButton(selectButton, false);
        selectButton.setPreferredSize(new Dimension(125, 34));
        inputRow.add(selectButton, BorderLayout.EAST);
        details.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        details.setForeground(MUTED);
        card.add(title, BorderLayout.NORTH);
        card.add(inputRow, BorderLayout.CENTER);
        card.add(details, BorderLayout.SOUTH);
        return card;
    }

    private void styleButton(JButton button, boolean primary) {
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setPreferredSize(new Dimension(110, 35));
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

    private void loadBorrowingPeriod() {
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                return libraryService.getBorrowingPeriodDays();
            }

            @Override
            protected void done() {
                try {
                    borrowingDays.setValue(get());
                    updatePeriodLabel();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Loading borrowing period was interrupted.");
                } catch (ExecutionException exception) {
                    showError("Could not load borrowing period: " + rootMessage(exception));
                }
            }
        }.execute();
    }

    private void saveBorrowingPeriod() {
        int days = (Integer) borrowingDays.getValue();
        savePeriodButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                libraryService.setBorrowingPeriodDays(days);
                return null;
            }

            @Override
            protected void done() {
                savePeriodButton.setEnabled(true);
                try {
                    get();
                    updatePeriodLabel();
                    issueStatus.setForeground(new Color(21, 128, 61));
                    issueStatus.setText("Borrowing period saved: " + days + " days.");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Saving borrowing period was interrupted.");
                } catch (ExecutionException exception) {
                    showError("Could not save borrowing period: " + rootMessage(exception));
                }
            }
        }.execute();
    }

    private void updatePeriodLabel() {
        periodLabel.setText("Borrowing period (days)");
    }

    private void chooseMember() {
        String query = memberSearch.getText().trim();
        setSelectionControlsEnabled(false);
        new SwingWorker<MemberDAO.PageResult, Void>() {
            @Override
            protected MemberDAO.PageResult doInBackground() throws Exception {
                return memberDAO.search(query, 0, 30);
            }

            @Override
            protected void done() {
                try {
                    MemberDAO.PageResult result = get();
                    if (result.members().isEmpty()) {
                        showInformation("No members matched that search.");
                        return;
                    }
                    Member member = chooseMemberFromList(result.members());
                    if (member != null) {
                        selectedMember = member;
                        memberDetails.setText(member.memberId() + "  |  " + member.name()
                                + "  |  " + member.department() + "  |  " + member.status());
                        memberDetails.setToolTipText("Email: " + member.email()
                                + " | Phone: " + member.phone());
                        memberDetails.setForeground("ACTIVE".equals(member.status())
                                ? new Color(21, 128, 61) : new Color(185, 28, 28));
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Member search was interrupted.");
                } catch (ExecutionException exception) {
                    showError("Could not search members: " + rootMessage(exception));
                } finally {
                    setSelectionControlsEnabled(true);
                }
            }
        }.execute();
    }

    private Member chooseMemberFromList(List<Member> members) {
        DefaultTableModel model = new DefaultTableModel(
                new Object[]{"Member ID", "Name", "Department", "Email", "Status"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (Member member : members) {
            model.addRow(new Object[]{member.memberId(), member.name(), member.department(),
                    member.email(), member.status()});
        }
        JTable table = createChooserTable(model, new int[]{290, 170, 140, 230, 85});
        return showChooser("Select a member", table, members);
    }

    private void chooseBook() {
        String query = bookSearch.getText().trim();
        setSelectionControlsEnabled(false);
        new SwingWorker<BookDAO.PageResult, Void>() {
            @Override
            protected BookDAO.PageResult doInBackground() throws Exception {
                if (query.matches("\\d+")) {
                    Book exact = bookDAO.findById(Integer.parseInt(query));
                    if (exact != null) {
                        return new BookDAO.PageResult(List.of(exact), 1);
                    }
                }
                return bookDAO.search(query, 0, 30);
            }

            @Override
            protected void done() {
                try {
                    BookDAO.PageResult result = get();
                    if (result.books().isEmpty()) {
                        showInformation("No books matched that search.");
                        return;
                    }
                    Book book = chooseBookFromList(result.books());
                    if (book != null) {
                        selectedBook = book;
                        bookDetails.setText("ID " + book.bookId() + "  |  " + book.title()
                                + "  |  " + book.authors() + "  |  ISBN: " + book.isbn()
                                + "  |  Available copies: " + book.availableCopies());
                        bookDetails.setForeground(book.availableCopies() > 0
                                ? new Color(21, 128, 61) : new Color(185, 28, 28));
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Book search was interrupted.");
                } catch (ExecutionException exception) {
                    showError("Could not search books: " + rootMessage(exception));
                } finally {
                    setSelectionControlsEnabled(true);
                }
            }
        }.execute();
    }

    private Book chooseBookFromList(List<Book> books) {
        DefaultTableModel model = new DefaultTableModel(
                new Object[]{"ID", "Title", "Author(s)", "ISBN", "Available"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (Book book : books) {
            model.addRow(new Object[]{book.bookId(), book.title(), book.authors(),
                    book.isbn(), book.availableCopies()});
        }
        JTable table = createChooserTable(model, new int[]{60, 300, 180, 110, 80});
        return showChooser("Select a book", table, books);
    }

    private JTable createChooserTable(DefaultTableModel model, int[] widths) {
        JTable table = new JTable(model);
        table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        table.setAutoCreateRowSorter(true);
        table.setRowHeight(25);
        for (int column = 0; column < widths.length; column++) {
            table.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        return table;
    }

    private <T> T showChooser(String title, JTable table, List<T> choices) {
        if (!choices.isEmpty()) {
            table.setRowSelectionInterval(0, 0);
        }
        JScrollPane scrollPane = new JScrollPane(table);
        scrollPane.setPreferredSize(new Dimension(750, Math.min(350, 50 + choices.size() * 26)));
        int answer = JOptionPane.showConfirmDialog(this, scrollPane, title,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (answer != JOptionPane.OK_OPTION || table.getSelectedRow() < 0) {
            return null;
        }
        int modelRow = table.convertRowIndexToModel(table.getSelectedRow());
        return choices.get(modelRow);
    }

    private void confirmAndIssue() {
        if (selectedMember == null) {
            showError("Find and select a member first.");
            return;
        }
        if (!"ACTIVE".equals(selectedMember.status())) {
            showError("Only active members can borrow books.");
            return;
        }
        if (selectedBook == null) {
            showError("Find and select a book first.");
            return;
        }
        if (selectedBook.availableCopies() <= 0) {
            showError("This book has no available copies.");
            return;
        }

        int days = (Integer) borrowingDays.getValue();
        issueButton.setEnabled(false);
        new SwingWorker<DateWindow, Void>() {
            @Override
            protected DateWindow doInBackground() throws Exception {
                return libraryService.getDateWindow(days);
            }

            @Override
            protected void done() {
                try {
                    DateWindow dateWindow = get();
                    String message = "Issue \"" + selectedBook.title() + "\" to "
                            + selectedMember.name() + "?\n\nIssue date: "
                            + dateWindow.issueDate().format(DateTimeFormatter.ISO_DATE)
                            + "\nDue date: "
                            + dateWindow.dueDate().format(DateTimeFormatter.ISO_DATE)
                            + "\nBorrowing period: " + days + " days";
                    int answer = JOptionPane.showConfirmDialog(IssueBookPanel.this,
                            message, "Confirm book issue",
                            JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
                    if (answer == JOptionPane.YES_OPTION) {
                        issueSelected(days);
                    } else {
                        issueButton.setEnabled(true);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    issueButton.setEnabled(true);
                    showError("Due date calculation was interrupted.");
                } catch (ExecutionException exception) {
                    issueButton.setEnabled(true);
                    showError("Could not calculate due date: " + rootMessage(exception));
                }
            }
        }.execute();
    }

    private void issueSelected(int days) {
        String memberId = selectedMember.memberId();
        int bookId = selectedBook.bookId();
        new SwingWorker<Transaction, Void>() {
            @Override
            protected Transaction doInBackground() throws Exception {
                return libraryService.issueBook(memberId, bookId, days);
            }

            @Override
            protected void done() {
                issueButton.setEnabled(true);
                try {
                    Transaction transaction = get();
                    issueStatus.setForeground(new Color(21, 128, 61));
                    issueStatus.setText("Issued successfully: " + transaction.transactionId()
                            + " (due " + transaction.dueDate() + ")");
                    selectedBook = new Book(selectedBook.bookId(), selectedBook.title(),
                            selectedBook.authors(), selectedBook.isbn(), selectedBook.isbn13(),
                            selectedBook.publisher(), selectedBook.publicationDate(),
                            selectedBook.languageCode(), selectedBook.averageRating(),
                            selectedBook.numPages(), selectedBook.totalCopies(),
                            Math.max(0, selectedBook.availableCopies() - 1));
                    bookDetails.setText("ID " + selectedBook.bookId() + "  |  "
                            + selectedBook.title() + "  |  " + selectedBook.authors()
                            + "  |  ISBN: " + selectedBook.isbn()
                            + "  |  Available copies: " + selectedBook.availableCopies());
                    if (selectedBook.availableCopies() == 0) {
                        bookDetails.setForeground(new Color(185, 28, 28));
                    }
                    currentPage = 0;
                    loadPage();
                    onIssueCompleted.run();
                    JOptionPane.showMessageDialog(IssueBookPanel.this,
                            "Book issued successfully.\nTransaction ID: "
                                    + transaction.transactionId()
                                    + "\nDue date: " + transaction.dueDate(),
                            "Book Issued", JOptionPane.INFORMATION_MESSAGE);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Book issuing was interrupted.");
                } catch (ExecutionException exception) {
                    showError(rootMessage(exception));
                    refreshSelectedBook();
                }
            }
        }.execute();
    }

    private void refreshSelectedBook() {
        if (selectedBook == null) {
            return;
        }
        int bookId = selectedBook.bookId();
        new SwingWorker<Book, Void>() {
            @Override
            protected Book doInBackground() throws Exception {
                return bookDAO.findById(bookId);
            }

            @Override
            protected void done() {
                try {
                    Book latest = get();
                    if (latest != null) {
                        selectedBook = latest;
                        bookDetails.setText("ID " + latest.bookId() + "  |  "
                                + latest.title() + "  |  " + latest.authors()
                                + "  |  ISBN: " + latest.isbn()
                                + "  |  Available copies: " + latest.availableCopies());
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException exception) {
                    showError("Could not refresh book availability: " + rootMessage(exception));
                }
            }
        }.execute();
    }

    private void applySearch() {
        currentPage = 0;
        loadPage();
    }

    public void refreshData() {
        currentPage = 0;
        loadBorrowingPeriod();
        loadPage();
        if (selectedBook != null) {
            refreshSelectedBook();
        }
    }

    private void loadPage() {
        if (loadWorker != null && !loadWorker.isDone()) {
            loadWorker.cancel(true);
        }
        final int requestedPage = currentPage;
        final String query = issueSearch.getText().trim();
        setTableLoading(true);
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
                                transaction.issueDate(), transaction.dueDate(), transaction.status()
                        });
                    }
                    int pages = Math.max(1,
                            (int) ((totalTransactions + PAGE_SIZE - 1) / PAGE_SIZE));
                    pageLabel.setText("Page " + (currentPage + 1) + " of " + pages);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException exception) {
                    showError("Could not load current issues: " + rootMessage(exception));
                } catch (CancellationException ignored) {
                    // A more recent page or search request has replaced this one.
                } finally {
                    if (loadWorker == this) {
                        setTableLoading(false);
                    }
                }
            }
        };
        loadWorker.execute();
    }

    private void setTableLoading(boolean loading) {
        searchButton.setEnabled(!loading);
        refreshButton.setEnabled(!loading);
        previousButton.setEnabled(!loading && currentPage > 0);
        nextButton.setEnabled(!loading
                && (long) (currentPage + 1) * PAGE_SIZE < totalTransactions);
    }

    private void setSelectionControlsEnabled(boolean enabled) {
        selectMemberButton.setEnabled(enabled);
        selectBookButton.setEnabled(enabled);
    }

    private void showError(String message) {
        issueStatus.setForeground(new Color(185, 28, 28));
        issueStatus.setText(message);
        JOptionPane.showMessageDialog(this, message, "Book Issuing Error",
                JOptionPane.ERROR_MESSAGE);
    }

    private void showInformation(String message) {
        JOptionPane.showMessageDialog(this, message,
                "Book Issuing", JOptionPane.INFORMATION_MESSAGE);
    }

    private String rootMessage(Exception exception) {
        Throwable cause = exception.getCause();
        return cause == null || cause.getMessage() == null
                ? exception.getMessage() : cause.getMessage();
    }
}
