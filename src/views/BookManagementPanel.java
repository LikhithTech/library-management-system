package views;

import dao.BookDAO;
import dao.BookDAO.PageResult;
import models.Book;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.border.EmptyBorder;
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
import java.util.concurrent.ExecutionException;

/**
 * Paginated catalogue search, display, and editing interface.
 */
@SuppressWarnings("serial")
public final class BookManagementPanel extends JPanel {
    private static final Color BACKGROUND = new Color(243, 246, 250);
    private static final Color BLUE = new Color(55, 111, 160);
    private static final Color TEXT = new Color(35, 48, 69);
    private static final Color MUTED = new Color(112, 126, 145);
    private static final int PAGE_SIZE = 50;

    private final BookDAO bookDAO = new BookDAO();
    private final Runnable onBooksChanged;
    private final JTextField searchField = new JTextField();
    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel pageLabel = new JLabel("Page 1 of 1");
    private final JButton searchButton = new JButton("Search");
    private final JButton clearButton = new JButton("Clear search");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton addButton = new JButton("Add book");
    private final JButton editButton = new JButton("Edit selected");
    private final JButton deleteButton = new JButton("Delete selected");
    private final JButton previousButton = new JButton("Previous");
    private final JButton nextButton = new JButton("Next");
    private final DefaultTableModel tableModel = new DefaultTableModel(new Object[]{
            "ID", "Title", "Author(s)", "ISBN", "ISBN-13", "Publisher",
            "Total copies", "Available", "Status"
    }, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);
    private int currentPage;
    private long totalBooks;
    private SwingWorker<PageResult, Void> loadWorker;

    public BookManagementPanel(Runnable onBooksChanged) {
        super(new BorderLayout(0, 14));
        this.onBooksChanged = onBooksChanged;
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(22, 26, 22, 26));
        buildInterface();
        loadPage();
    }

    private void buildInterface() {
        JPanel header = new JPanel(new BorderLayout(0, 5));
        header.setOpaque(false);
        JLabel title = new JLabel("Book management");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Search and manage the library catalogue and copy counts");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setForeground(MUTED);
        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);

        JPanel searchBar = new JPanel(new BorderLayout(9, 0));
        searchBar.setOpaque(false);
        searchField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        searchField.setPreferredSize(new Dimension(200, 38));
        searchField.setToolTipText("Search title, author, ISBN, ISBN-13, or publisher");
        searchField.addActionListener(event -> applySearch());
        searchBar.add(searchField, BorderLayout.CENTER);

        JPanel searchActions = new JPanel(new GridLayout(1, 3, 8, 0));
        searchActions.setOpaque(false);
        styleButton(searchButton, true);
        styleButton(clearButton, false);
        styleButton(refreshButton, false);
        searchButton.addActionListener(event -> applySearch());
        clearButton.addActionListener(event -> {
            searchField.setText("");
            currentPage = 0;
            loadPage();
        });
        refreshButton.addActionListener(event -> loadPage());
        searchActions.add(searchButton);
        searchActions.add(clearButton);
        searchActions.add(refreshButton);
        searchBar.add(searchActions, BorderLayout.EAST);

        JPanel actions = new JPanel(new GridLayout(1, 3, 8, 0));
        actions.setOpaque(false);
        styleButton(addButton, true);
        styleButton(editButton, false);
        styleButton(deleteButton, false);
        addButton.addActionListener(event -> openBookDialog(null));
        editButton.addActionListener(event -> editSelectedBook());
        deleteButton.addActionListener(event -> deleteSelectedBook());
        actions.add(addButton);
        actions.add(editButton);
        actions.add(deleteButton);

        JPanel topControls = new JPanel(new BorderLayout(0, 11));
        topControls.setOpaque(false);
        topControls.add(searchBar, BorderLayout.CENTER);
        topControls.add(actions, BorderLayout.SOUTH);

        JPanel top = new JPanel(new BorderLayout(0, 17));
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(topControls, BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);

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
        int[] widths = {60, 300, 210, 110, 125, 210, 90, 90, 110};
        for (int column = 0; column < widths.length; column++) {
            table.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                boolean selected = table.getSelectedRow() >= 0;
                editButton.setEnabled(selected);
                deleteButton.setEnabled(selected);
            }
        });
        editButton.setEnabled(false);
        deleteButton.setEnabled(false);
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setOpaque(false);
        statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setForeground(MUTED);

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
            if ((long) (currentPage + 1) * PAGE_SIZE < totalBooks) {
                currentPage++;
                loadPage();
            }
        });
        pageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        pageLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        pageLabel.setForeground(TEXT);
        pagination.add(previousButton);
        pagination.add(pageLabel);
        pagination.add(nextButton);

        footer.add(statusLabel, BorderLayout.CENTER);
        footer.add(pagination, BorderLayout.EAST);
        add(footer, BorderLayout.SOUTH);
    }

    private void styleButton(JButton button, boolean primary) {
        button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setPreferredSize(new Dimension(125, 37));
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

        final int requestedPage = currentPage;
        final String query = searchField.getText().trim();
        setLoading(true);
        statusLabel.setText("Loading catalogue...");

        loadWorker = new SwingWorker<>() {
            @Override
            protected PageResult doInBackground() throws Exception {
                return bookDAO.search(query, requestedPage, PAGE_SIZE);
            }

            @Override
            protected void done() {
                try {
                    PageResult result = get();
                    if (requestedPage != currentPage) {
                        return;
                    }
                    totalBooks = result.totalBooks();
                    tableModel.setRowCount(0);
                    for (Book book : result.books()) {
                        tableModel.addRow(new Object[]{
                                book.bookId(), book.title(), book.authors(),
                                book.isbn(), book.isbn13(), book.publisher(),
                                book.totalCopies(), book.availableCopies(),
                                book.availabilityStatus()
                        });
                    }

                    int pageCount = Math.max(1, (int) ((totalBooks + PAGE_SIZE - 1) / PAGE_SIZE));
                    pageLabel.setText("Page " + (currentPage + 1) + " of " + pageCount);
                    previousButton.setEnabled(currentPage > 0);
                    nextButton.setEnabled((long) (currentPage + 1) * PAGE_SIZE < totalBooks);
                    statusLabel.setText("Showing " + result.books().size() + " of "
                            + totalBooks + " books. Search covers title, author, ISBN, and publisher.");
                    statusLabel.setForeground(MUTED);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException exception) {
                    showError("Could not load books: " + rootMessage(exception));
                } catch (java.util.concurrent.CancellationException ignored) {
                    // A newer page or search request has replaced this one.
                } finally {
                    if (loadWorker == this) {
                        setLoading(false);
                    }
                }
            }
        };
        loadWorker.execute();
    }

    private void openBookDialog(Book existing) {
        BookForm form = new BookForm(this, existing);
        Book editedBook = form.showDialog();
        if (editedBook == null) {
            return;
        }

        runMutation(existing == null ? "Book added successfully." : "Book updated successfully.",
                () -> {
                    if (existing == null) {
                        bookDAO.add(editedBook);
                    } else {
                        bookDAO.update(editedBook);
                    }
                });
    }

    private void editSelectedBook() {
        int selected = selectedBookId();
        if (selected <= 0) {
            return;
        }

        setLoading(true);
        new SwingWorker<Book, Void>() {
            @Override
            protected Book doInBackground() throws Exception {
                return bookDAO.findById(selected);
            }

            @Override
            protected void done() {
                try {
                    Book book = get();
                    if (book == null) {
                        showError("The selected book no longer exists. Refresh and try again.");
                    } else {
                        setLoading(false);
                        openBookDialog(book);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Loading the selected book was interrupted.");
                    setLoading(false);
                } catch (ExecutionException exception) {
                    showError("Could not load the selected book: " + rootMessage(exception));
                    setLoading(false);
                }
            }
        }.execute();
    }

    private void deleteSelectedBook() {
        int bookId = selectedBookId();
        if (bookId <= 0) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "Delete the selected book? This cannot be undone.",
                "Confirm book deletion", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        runMutation("Book deleted successfully.", () -> bookDAO.delete(bookId));
    }

    private int selectedBookId() {
        int selectedViewRow = table.getSelectedRow();
        if (selectedViewRow < 0) {
            showError("Select a book first.");
            return -1;
        }
        int modelRow = table.convertRowIndexToModel(selectedViewRow);
        return (Integer) tableModel.getValueAt(modelRow, 0);
    }

    private void runMutation(String successMessage, SqlAction action) {
        setLoading(true);
        statusLabel.setText("Saving changes...");

        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                action.run();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    statusLabel.setText(successMessage);
                    currentPage = 0;
                    onBooksChanged.run();
                    loadPage();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("The operation was interrupted.");
                    setLoading(false);
                } catch (ExecutionException exception) {
                    showError(rootMessage(exception));
                    setLoading(false);
                }
            }
        }.execute();
    }

    private void setLoading(boolean loading) {
        searchButton.setEnabled(!loading);
        clearButton.setEnabled(!loading);
        refreshButton.setEnabled(!loading);
        addButton.setEnabled(!loading);
        if (loading) {
            editButton.setEnabled(false);
            deleteButton.setEnabled(false);
            previousButton.setEnabled(false);
            nextButton.setEnabled(false);
        } else {
            boolean selected = table.getSelectedRow() >= 0;
            editButton.setEnabled(selected);
            deleteButton.setEnabled(selected);
            previousButton.setEnabled(currentPage > 0);
            nextButton.setEnabled((long) (currentPage + 1) * PAGE_SIZE < totalBooks);
        }
    }

    private void showError(String message) {
        statusLabel.setText(message);
        statusLabel.setForeground(new Color(185, 28, 28));
        JOptionPane.showMessageDialog(this, message, "Book Management Error",
                JOptionPane.ERROR_MESSAGE);
    }

    private String rootMessage(Exception exception) {
        Throwable cause = exception.getCause();
        return cause == null || cause.getMessage() == null
                ? exception.getMessage() : cause.getMessage();
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws Exception;
    }

    private static final class BookForm {
        private final JDialog dialog;
        private final JPanel owner;
        private final JTextField title = new JTextField(28);
        private final JTextField authors = new JTextField(28);
        private final JTextField isbn = new JTextField(28);
        private final JTextField isbn13 = new JTextField(28);
        private final JTextField publisher = new JTextField(28);
        private final JTextField publicationDate = new JTextField(28);
        private final JTextField languageCode = new JTextField(28);
        private final JTextField rating = new JTextField(28);
        private final JTextField numPages = new JTextField(28);
        private final JTextField totalCopies = new JTextField(28);
        private final Book existing;
        private Book result;

        private BookForm(JPanel parent, Book existing) {
            this.owner = parent;
            this.existing = existing;
            dialog = new JDialog(javax.swing.SwingUtilities.getWindowAncestor(parent),
                    existing == null ? "Add book" : "Edit book",
                    java.awt.Dialog.ModalityType.APPLICATION_MODAL);
            build();
            if (existing != null) {
                populate(existing);
            } else {
                totalCopies.setText("1");
            }
        }

        private void build() {
            JPanel fields = new JPanel(new GridBagLayout());
            fields.setBorder(new EmptyBorder(10, 14, 8, 14));
            String[] labels = {
                    "Title *", "Author(s)", "ISBN", "ISBN-13", "Publisher",
                    "Publication date", "Language code", "Average rating (0-5)",
                    "Number of pages", "Total copies"
            };
            JTextField[] inputs = {
                    title, authors, isbn, isbn13, publisher,
                    publicationDate, languageCode, rating, numPages, totalCopies
            };

            GridBagConstraints constraints = new GridBagConstraints();
            constraints.insets = new Insets(5, 6, 5, 6);
            constraints.anchor = GridBagConstraints.WEST;
            for (int row = 0; row < labels.length; row++) {
                constraints.gridx = 0;
                constraints.gridy = row;
                constraints.weightx = 0;
                constraints.fill = GridBagConstraints.NONE;
                fields.add(new JLabel(labels[row]), constraints);
                constraints.gridx = 1;
                constraints.weightx = 1;
                constraints.fill = GridBagConstraints.HORIZONTAL;
                fields.add(inputs[row], constraints);
            }

            JLabel help = new JLabel("ISBN fields are stored as text. Available copies are calculated "
                    + "from total copies and active loans.");
            help.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            help.setForeground(MUTED);

            JButton save = new JButton(existing == null ? "Add book" : "Save changes");
            JButton cancel = new JButton("Cancel");
            save.addActionListener(event -> save());
            cancel.addActionListener(event -> dialog.dispose());

            JPanel footer = new JPanel(new BorderLayout(8, 8));
            footer.setBorder(new EmptyBorder(4, 18, 12, 18));
            JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
            buttons.add(save);
            buttons.add(cancel);
            footer.add(help, BorderLayout.NORTH);
            footer.add(buttons, BorderLayout.SOUTH);

            dialog.setLayout(new BorderLayout());
            dialog.add(fields, BorderLayout.CENTER);
            dialog.add(footer, BorderLayout.SOUTH);
            dialog.pack();
            dialog.setMinimumSize(new Dimension(540, dialog.getHeight()));
            dialog.setLocationRelativeTo(owner);
        }

        private void populate(Book book) {
            title.setText(book.title());
            authors.setText(book.authors());
            isbn.setText(book.isbn());
            isbn13.setText(book.isbn13());
            publisher.setText(book.publisher());
            publicationDate.setText(book.publicationDate());
            languageCode.setText(book.languageCode());
            rating.setText(book.averageRating() == null ? "" : book.averageRating().toString());
            numPages.setText(book.numPages() == null ? "" : book.numPages().toString());
            totalCopies.setText(Integer.toString(book.totalCopies()));
        }

        private void save() {
            try {
                String cleanTitle = title.getText().trim();
                if (cleanTitle.isEmpty()) {
                    throw new IllegalArgumentException("Book title is required.");
                }

                Double parsedRating = rating.getText().isBlank()
                        ? null : Double.parseDouble(rating.getText().trim());
                Integer parsedPages = numPages.getText().isBlank()
                        ? null : Integer.parseInt(numPages.getText().trim());
                int parsedCopies = Integer.parseInt(totalCopies.getText().trim());

                if (parsedRating != null && (!Double.isFinite(parsedRating)
                        || parsedRating < 0 || parsedRating > 5)) {
                    throw new IllegalArgumentException("Average rating must be between 0 and 5.");
                }
                if (parsedPages != null && parsedPages < 0) {
                    throw new IllegalArgumentException("Number of pages cannot be negative.");
                }
                if (parsedCopies < 0) {
                    throw new IllegalArgumentException("Total copies cannot be negative.");
                }

                result = new Book(existing == null ? 0 : existing.bookId(),
                        cleanTitle,
                        blankToNull(authors.getText()),
                        blankToNull(isbn.getText()),
                        blankToNull(isbn13.getText()),
                        blankToNull(publisher.getText()),
                        blankToNull(publicationDate.getText()),
                        blankToNull(languageCode.getText()),
                        parsedRating,
                        parsedPages,
                        parsedCopies,
                        parsedCopies);
                dialog.dispose();
            } catch (NumberFormatException exception) {
                JOptionPane.showMessageDialog(dialog,
                        "Rating, page count, and total copies must contain valid numbers.",
                        "Check book details", JOptionPane.ERROR_MESSAGE);
            } catch (IllegalArgumentException exception) {
                JOptionPane.showMessageDialog(dialog, exception.getMessage(),
                        "Check book details", JOptionPane.ERROR_MESSAGE);
            }
        }

        private Book showDialog() {
            dialog.setVisible(true);
            return result;
        }

        private static String blankToNull(String value) {
            String trimmed = value == null ? "" : value.trim();
            return trimmed.isEmpty() ? null : trimmed;
        }
    }
}
