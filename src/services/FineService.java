package services;

import dao.TransactionDAO;
import dao.FineDAO;
import dao.FineDAO.PageResult;
import dao.FineDAO.Payment;
import dao.FineDAO.PaymentResult;
import dao.FineDAO.Summary;
import models.Transaction;
import models.Transaction.ReturnResult;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/**
 * Configures daily late fines and calculates return previews and charges.
 */
public final class FineService {
    private final TransactionDAO transactionDAO = new TransactionDAO();
    private final FineDAO fineDAO = new FineDAO();

    public double getFinePerDay() throws SQLException {
        return getFinePerDayAmount().doubleValue();
    }

    public void setFinePerDay(double amount) throws SQLException {
        if (!Double.isFinite(amount)) {
            throw new IllegalArgumentException("Fine per day must be a valid amount.");
        }
        setFinePerDayAmount(BigDecimal.valueOf(amount));
    }

    public BigDecimal getFinePerDayAmount() throws SQLException {
        return fineDAO.getFinePerDay();
    }

    public void setFinePerDayAmount(BigDecimal amount) throws SQLException {
        fineDAO.setFinePerDay(amount);
    }

    public PageResult searchFines(String query, String status, int page, int pageSize)
            throws SQLException {
        return fineDAO.search(query, status, page, pageSize);
    }

    public Summary getFineSummary() throws SQLException {
        return fineDAO.loadSummary();
    }

    public List<Payment> getPaymentHistory(int fineId) throws SQLException {
        return fineDAO.loadPaymentHistory(fineId);
    }

    public PaymentResult recordPayment(int fineId, BigDecimal amount, String requestKey)
            throws SQLException {
        return fineDAO.makePayment(fineId, amount, requestKey);
    }

    public ReturnResult previewReturn(String transactionId) throws SQLException {
        return transactionDAO.previewReturn(transactionId);
    }

    public ReturnResult returnBook(String transactionId) throws SQLException {
        return transactionDAO.returnBook(transactionId);
    }

    public double calculateFine(long overdueDays, double finePerDay) {
        if (overdueDays < 0 || !Double.isFinite(finePerDay) || finePerDay < 0) {
            throw new IllegalArgumentException("Overdue days and daily fine must be non-negative.");
        }
        return overdueDays * finePerDay;
    }
}
