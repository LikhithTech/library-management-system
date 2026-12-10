package services;

import dao.ReportDAO;
import dao.ReportDAO.PageResult;
import dao.ReportDAO.ReportFilter;
import dao.ReportDAO.ReportType;

import database.DBConnection;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

/**
 * Coordinates report queries and successful-export activity logging.
 */
public final class ReportService {
    private final ReportDAO reportDAO = new ReportDAO();

    public PageResult loadPage(ReportFilter filter, int page, int pageSize) throws SQLException {
        return reportDAO.loadPage(filter, page, pageSize);
    }

    public java.util.List<String> headers(ReportType type) {
        return reportDAO.headers(type);
    }

    public void exportAll(ReportFilter filter, CSVRowWriter writer) throws SQLException {
        reportDAO.exportAll(filter, row -> {
            try {
                writer.write(row);
            } catch (IOException exception) {
                throw new ExportWriteException(exception);
            }
        });
    }

    public void recordExport(ReportType type, String fileName, long rows) throws SQLException {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO activity_logs(activity_type, description)
                     VALUES ('REPORT_EXPORTED', ?)
                     """)) {
            statement.setString(1, "Exported " + type + " report with " + rows
                    + " row(s) to " + fileName);
            statement.executeUpdate();
        }
    }

    public interface CSVRowWriter {
        void write(java.util.List<String> values) throws IOException;
    }

    public static final class ExportWriteException extends SQLException {
        private static final long serialVersionUID = 1L;

        public ExportWriteException(IOException cause) {
            super("Could not write report CSV.", cause);
        }
    }
}
