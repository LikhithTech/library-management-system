package views;

import dao.MemberDAO;
import dao.MemberDAO.BorrowingHistory;
import dao.MemberDAO.PageResult;
import models.Member;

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
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

/**
 * Paginated member registration, editing, status, and history interface.
 */
@SuppressWarnings("serial")
public final class MemberManagementPanel extends JPanel {
    private static final Color BACKGROUND = new Color(243, 246, 250);
    private static final Color BLUE = new Color(55, 111, 160);
    private static final Color TEXT = new Color(35, 48, 69);
    private static final Color MUTED = new Color(112, 126, 145);
    private static final int PAGE_SIZE = 50;

    private final MemberDAO memberDAO = new MemberDAO();
    private final Runnable onMembersChanged;
    private final JTextField searchField = new JTextField();
    private final JLabel statusLabel = new JLabel(" ");
    private final JLabel pageLabel = new JLabel("Page 1 of 1");
    private final JButton searchButton = new JButton("Search");
    private final JButton clearButton = new JButton("Clear search");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton registerButton = new JButton("Register member");
    private final JButton editButton = new JButton("Edit selected");
    private final JButton statusButton = new JButton("Deactivate");
    private final JButton historyButton = new JButton("Borrowing history");
    private final JButton deleteButton = new JButton("Delete selected");
    private final JButton previousButton = new JButton("Previous");
    private final JButton nextButton = new JButton("Next");
    private final DefaultTableModel tableModel = new DefaultTableModel(new Object[]{
            "Member ID", "Name", "Department", "Email", "Phone",
            "Registration date", "Status"
    }, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final JTable table = new JTable(tableModel);
    private int currentPage;
    private long totalMembers;
    private SwingWorker<PageResult, Void> loadWorker;

    public MemberManagementPanel(Runnable onMembersChanged) {
        super(new BorderLayout(0, 14));
        this.onMembersChanged = onMembersChanged;
        setBackground(BACKGROUND);
        setBorder(BorderFactory.createEmptyBorder(22, 26, 22, 26));
        buildInterface();
        loadPage();
    }

    private void buildInterface() {
        JPanel header = new JPanel(new BorderLayout(0, 5));
        header.setOpaque(false);
        JLabel title = new JLabel("Member management");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22));
        title.setForeground(TEXT);
        JLabel subtitle = new JLabel("Register members, update their details, and review borrowing history");
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        subtitle.setForeground(MUTED);
        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);

        JPanel searchBar = new JPanel(new BorderLayout(9, 0));
        searchBar.setOpaque(false);
        searchField.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        searchField.setPreferredSize(new Dimension(200, 38));
        searchField.setToolTipText("Search by member ID, name, department, email, or phone");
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

        JPanel actions = new JPanel(new GridLayout(1, 5, 8, 0));
        actions.setOpaque(false);
        styleButton(registerButton, true);
        styleButton(editButton, false);
        styleButton(statusButton, false);
        styleButton(historyButton, false);
        styleButton(deleteButton, false);
        registerButton.addActionListener(event -> openMemberDialog(null));
        editButton.addActionListener(event -> editSelectedMember());
        statusButton.addActionListener(event -> changeSelectedStatus());
        historyButton.addActionListener(event -> showSelectedHistory());
        deleteButton.addActionListener(event -> deleteSelectedMember());
        actions.add(registerButton);
        actions.add(editButton);
        actions.add(statusButton);
        actions.add(historyButton);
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
        int[] widths = {290, 190, 160, 240, 150, 140, 100};
        for (int column = 0; column < widths.length; column++) {
            table.getColumnModel().getColumn(column).setPreferredWidth(widths[column]);
        }
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateSelectionButtons();
            }
        });
        setSelectionActionsEnabled(false);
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
            if ((long) (currentPage + 1) * PAGE_SIZE < totalMembers) {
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
        statusLabel.setText("Loading members...");

        loadWorker = new SwingWorker<>() {
            @Override
            protected PageResult doInBackground() throws Exception {
                return memberDAO.search(query, requestedPage, PAGE_SIZE);
            }

            @Override
            protected void done() {
                try {
                    PageResult result = get();
                    if (requestedPage != currentPage) {
                        return;
                    }
                    totalMembers = result.totalMembers();
                    tableModel.setRowCount(0);
                    for (Member member : result.members()) {
                        tableModel.addRow(new Object[]{
                                member.memberId(), member.name(), member.department(),
                                member.email(), member.phone(), member.registrationDate(),
                                member.status()
                        });
                    }
                    int pageCount = Math.max(1,
                            (int) ((totalMembers + PAGE_SIZE - 1) / PAGE_SIZE));
                    pageLabel.setText("Page " + (currentPage + 1) + " of " + pageCount);
                    statusLabel.setForeground(MUTED);
                    statusLabel.setText("Showing " + result.members().size() + " of "
                            + totalMembers + " members.");
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (ExecutionException exception) {
                    showError("Could not load members: " + rootMessage(exception));
                } catch (CancellationException ignored) {
                    // A more recent search or page request replaced this one.
                } finally {
                    if (loadWorker == this) {
                        setLoading(false);
                    }
                }
            }
        };
        loadWorker.execute();
    }

    private void openMemberDialog(Member existing) {
        MemberForm form = new MemberForm(this, existing);
        MemberForm.Values values = form.showDialog();
        if (values == null) {
            return;
        }
        runMutation(existing == null ? "Member registered successfully."
                        : "Member details updated successfully.",
                () -> {
                    if (existing == null) {
                        memberDAO.create(values.name(), values.department(), values.email(), values.phone());
                    } else {
                        Member edited = new Member(existing.memberId(), values.name(),
                                values.department(), values.email(), values.phone(),
                                existing.registrationDate(), existing.status());
                        memberDAO.update(edited);
                    }
                });
    }

    private void editSelectedMember() {
        String memberId = selectedMemberId();
        if (memberId == null) {
            return;
        }
        setLoading(true);
        new SwingWorker<Member, Void>() {
            @Override
            protected Member doInBackground() throws Exception {
                return memberDAO.findById(memberId);
            }

            @Override
            protected void done() {
                try {
                    Member member = get();
                    if (member == null) {
                        showError("The selected member no longer exists. Refresh and try again.");
                    } else {
                        setLoading(false);
                        openMemberDialog(member);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Loading the selected member was interrupted.");
                    setLoading(false);
                } catch (ExecutionException exception) {
                    showError("Could not load the selected member: " + rootMessage(exception));
                    setLoading(false);
                }
            }
        }.execute();
    }

    private void changeSelectedStatus() {
        String memberId = selectedMemberId();
        if (memberId == null) {
            return;
        }
        int modelRow = selectedModelRow();
        String currentStatus = (String) tableModel.getValueAt(modelRow, 6);
        boolean activate = "INACTIVE".equals(currentStatus);
        String action = activate ? "activate" : "deactivate";
        int choice = JOptionPane.showConfirmDialog(this,
                "Are you sure you want to " + action + " this member?",
                "Confirm member status change",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        runMutation("Member " + (activate ? "activated" : "deactivated") + " successfully.",
                () -> memberDAO.setActive(memberId, activate));
    }

    private void deleteSelectedMember() {
        String memberId = selectedMemberId();
        if (memberId == null) {
            return;
        }
        int choice = JOptionPane.showConfirmDialog(this,
                "Delete this member? Members with any borrowing history cannot be deleted.",
                "Confirm member deletion",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        runMutation("Member deleted successfully.", () -> memberDAO.delete(memberId));
    }

    private void showSelectedHistory() {
        String memberId = selectedMemberId();
        if (memberId == null) {
            return;
        }
        setLoading(true);
        new SwingWorker<List<BorrowingHistory>, Void>() {
            @Override
            protected List<BorrowingHistory> doInBackground() throws Exception {
                return memberDAO.loadBorrowingHistory(memberId);
            }

            @Override
            protected void done() {
                try {
                    List<BorrowingHistory> history = get();
                    if (history.isEmpty()) {
                        showInformation("This member has no borrowing history.");
                    } else {
                        showHistoryDialog(memberId, history);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showError("Loading borrowing history was interrupted.");
                } catch (ExecutionException exception) {
                    showError("Could not load borrowing history: " + rootMessage(exception));
                } finally {
                    setLoading(false);
                }
            }
        }.execute();
    }

    private void showHistoryDialog(String memberId, List<BorrowingHistory> history) {
        DefaultTableModel model = new DefaultTableModel(new Object[]{
                "Transaction ID", "Book title", "Issue date", "Due date",
                "Return date", "Status"
        }, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (BorrowingHistory item : history) {
            model.addRow(new Object[]{
                    item.transactionId(), item.title(), item.issueDate(),
                    item.dueDate(), item.returnDate(), item.status()
            });
        }
        JTable historyTable = new JTable(model);
        historyTable.setRowHeight(26);
        historyTable.setAutoCreateRowSorter(true);
        JScrollPane scrollPane = new JScrollPane(historyTable);
        scrollPane.setPreferredSize(new Dimension(780, 300));
        JOptionPane.showMessageDialog(this, scrollPane,
                "Borrowing history - " + memberId, JOptionPane.INFORMATION_MESSAGE);
    }

    private String selectedMemberId() {
        int modelRow = selectedModelRow();
        if (modelRow < 0) {
            showError("Select a member first.");
            return null;
        }
        return (String) tableModel.getValueAt(modelRow, 0);
    }

    private int selectedModelRow() {
        int selectedViewRow = table.getSelectedRow();
        return selectedViewRow < 0 ? -1 : table.convertRowIndexToModel(selectedViewRow);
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
                    statusLabel.setForeground(new Color(21, 128, 61));
                    statusLabel.setText(successMessage);
                    currentPage = 0;
                    onMembersChanged.run();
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
        registerButton.setEnabled(!loading);
        if (loading) {
            setSelectionActionsEnabled(false);
            previousButton.setEnabled(false);
            nextButton.setEnabled(false);
        } else {
            updateSelectionButtons();
            previousButton.setEnabled(currentPage > 0);
            nextButton.setEnabled((long) (currentPage + 1) * PAGE_SIZE < totalMembers);
        }
    }

    private void updateSelectionButtons() {
        boolean selected = table.getSelectedRow() >= 0;
        editButton.setEnabled(selected);
        statusButton.setEnabled(selected);
        historyButton.setEnabled(selected);
        deleteButton.setEnabled(selected);
        if (selected) {
            String status = (String) tableModel.getValueAt(selectedModelRow(), 6);
            statusButton.setText("ACTIVE".equals(status) ? "Deactivate" : "Activate");
        }
    }

    private void setSelectionActionsEnabled(boolean enabled) {
        editButton.setEnabled(enabled);
        statusButton.setEnabled(enabled);
        historyButton.setEnabled(enabled);
        deleteButton.setEnabled(enabled);
    }

    private void showError(String message) {
        statusLabel.setForeground(new Color(185, 28, 28));
        statusLabel.setText(message);
        JOptionPane.showMessageDialog(this, message, "Member Management Error",
                JOptionPane.ERROR_MESSAGE);
    }

    private void showInformation(String message) {
        JOptionPane.showMessageDialog(this, message,
                "Member Management", JOptionPane.INFORMATION_MESSAGE);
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

    private static final class MemberForm {
        private final JDialog dialog;
        private final JTextField name = new JTextField(28);
        private final JTextField department = new JTextField(28);
        private final JTextField email = new JTextField(28);
        private final JTextField phone = new JTextField(28);
        private final Member existing;
        private Values result;

        private MemberForm(JPanel owner, Member existing) {
            this.existing = existing;
            dialog = new JDialog(javax.swing.SwingUtilities.getWindowAncestor(owner),
                    existing == null ? "Register member" : "Edit member",
                    java.awt.Dialog.ModalityType.APPLICATION_MODAL);
            build(owner);
            if (existing != null) {
                name.setText(existing.name());
                department.setText(existing.department());
                email.setText(existing.email());
                phone.setText(existing.phone());
            }
        }

        private void build(JPanel owner) {
            JPanel fields = new JPanel(new GridBagLayout());
            fields.setBorder(new EmptyBorder(12, 16, 8, 16));
            String[] labels = {"Name *", "Department", "Email", "Phone"};
            JTextField[] inputs = {name, department, email, phone};

            GridBagConstraints constraints = new GridBagConstraints();
            constraints.insets = new Insets(6, 6, 6, 6);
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
            JLabel hint = new JLabel(existing == null
                    ? "The member ID and registration date will be generated automatically."
                    : "Member ID and original registration date cannot be changed.");
            hint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
            hint.setForeground(MUTED);

            JButton save = new JButton(existing == null ? "Register" : "Save changes");
            JButton cancel = new JButton("Cancel");
            save.addActionListener(event -> save());
            cancel.addActionListener(event -> dialog.dispose());
            JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
            buttons.add(save);
            buttons.add(cancel);
            JPanel footer = new JPanel(new BorderLayout(0, 8));
            footer.setBorder(new EmptyBorder(4, 20, 14, 20));
            footer.add(hint, BorderLayout.NORTH);
            footer.add(buttons, BorderLayout.SOUTH);

            dialog.setLayout(new BorderLayout());
            dialog.add(fields, BorderLayout.CENTER);
            dialog.add(footer, BorderLayout.SOUTH);
            dialog.pack();
            dialog.setMinimumSize(new Dimension(500, dialog.getHeight()));
            dialog.setLocationRelativeTo(owner);
        }

        private void save() {
            String cleanName = name.getText().trim();
            String cleanEmail = email.getText().trim();
            String cleanPhone = phone.getText().trim();
            if (cleanName.isEmpty()) {
                showValidationError("Member name is required.");
                return;
            }
            if (!cleanEmail.isEmpty()
                    && !cleanEmail.matches("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$")) {
                showValidationError("Enter a valid email address.");
                return;
            }
            if (!cleanPhone.isEmpty()) {
                String digits = cleanPhone.replaceAll("\\D", "");
                if (digits.length() < 7 || digits.length() > 15
                        || !cleanPhone.matches("[+0-9() .-]+")) {
                    showValidationError("Phone number must contain 7-15 digits and only standard separators.");
                    return;
                }
            }
            result = new Values(cleanName, blankToNull(department.getText()),
                    blankToNull(cleanEmail), blankToNull(cleanPhone));
            dialog.dispose();
        }

        private void showValidationError(String message) {
            JOptionPane.showMessageDialog(dialog, message,
                    "Check member details", JOptionPane.ERROR_MESSAGE);
        }

        private Values showDialog() {
            dialog.setVisible(true);
            return result;
        }

        private static String blankToNull(String value) {
            return value == null || value.isBlank() ? null : value.trim();
        }

        private record Values(String name, String department, String email, String phone) {
        }
    }
}
