package models;

import java.math.BigDecimal;

/**
 * A finalized late-return fine with its current payment balance.
 */
public record Fine(
        int fineId,
        String transactionId,
        String memberId,
        String memberName,
        String bookTitle,
        long overdueDays,
        BigDecimal totalFine,
        BigDecimal paidAmount,
        BigDecimal outstandingBalance,
        String paymentStatus,
        String paymentDate) {
}
