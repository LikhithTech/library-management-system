package models;

/**
 * An issued-book transaction displayed in the library system.
 */
public record Transaction(
        String transactionId,
        int bookId,
        String bookTitle,
        String isbn,
        String memberId,
        String memberName,
        String issueDate,
        String dueDate,
        String status) {

    public record ReturnResult(
            Transaction transaction,
            String returnDate,
            long overdueDays,
            double finePerDay,
            double fineAmount) {
    }
}
