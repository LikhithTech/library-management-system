package services;

import dao.ReportDAO.ReportFilter;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;

/**
 * Writes complete filtered reports as safe UTF-8 CSV files.
 */
public final class CSVExporter {
    private CSVExporter() {
    }

    public static long export(Path destination, boolean overwrite, List<String> headers,
                              ReportFilter filter, ReportService reportService) throws IOException {
        if (destination == null || headers == null || headers.isEmpty()) {
            throw new IllegalArgumentException("A destination and report headers are required.");
        }
        Path target = destination.toAbsolutePath().normalize();
        Path parent = target.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IOException("The selected destination folder does not exist.");
        }
        if (Files.exists(target) && !overwrite) {
            throw new java.nio.file.FileAlreadyExistsException(target.toString());
        }

        Path temporary = Files.createTempFile(parent, ".library-report-", ".tmp");
        long[] rows = {0};
        boolean installed = false;
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                writeRecord(writer, headers);
                try {
                    reportService.exportAll(filter, values -> {
                        if (Thread.currentThread().isInterrupted()) {
                            throw new IOException("Report export was cancelled.");
                        }
                        writeRecord(writer, protectValues(headers, values));
                        rows[0]++;
                    });
                } catch (ReportService.ExportWriteException exception) {
                    Throwable cause = exception.getCause();
                    if (cause instanceof IOException ioException) {
                        throw ioException;
                    }
                    throw new IOException("Could not write report CSV.", exception);
                } catch (java.sql.SQLException exception) {
                    throw new IOException("Could not read the complete report for export.", exception);
                }
            }

            if (overwrite) {
                try {
                    Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException exception) {
                    Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } else {
                Files.move(temporary, target);
            }
            installed = true;
            try {
                reportService.recordExport(filter.type(), target.getFileName().toString(), rows[0]);
            } catch (java.sql.SQLException exception) {
                throw new IOException("CSV was saved, but recording the export activity failed.", exception);
            }
            return rows[0];
        } finally {
            if (!installed) {
                Files.deleteIfExists(temporary);
            }
        }
    }

    private static List<String> protectValues(List<String> headers, List<String> values) {
        if (headers.size() != values.size()) {
            throw new IllegalArgumentException("Report row does not match the CSV header count.");
        }
        java.util.ArrayList<String> protectedValues = new java.util.ArrayList<>(values.size());
        for (int i = 0; i < values.size(); i++) {
            String header = headers.get(i).toLowerCase(Locale.ROOT);
            String value = values.get(i) == null ? "" : values.get(i);
            if (!value.isEmpty() && (header.equals("isbn") || header.equals("isbn-13")
                    || header.contains("member id") || header.contains("transaction id")
                    || header.contains("payment reference"))) {
                value = "'" + value;
            } else {
                int firstMeaningful = 0;
                while (firstMeaningful < value.length()) {
                    char character = value.charAt(firstMeaningful);
                    if (!Character.isWhitespace(character) && !Character.isISOControl(character)
                            && character != '\uFEFF') {
                        break;
                    }
                    firstMeaningful++;
                }
                if (firstMeaningful < value.length()
                        && "=+-@".indexOf(value.charAt(firstMeaningful)) >= 0) {
                    value = "'" + value;
                }
            }
            protectedValues.add(value);
        }
        return protectedValues;
    }

    private static void writeRecord(BufferedWriter writer, List<String> values) throws IOException {
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                writer.write(',');
            }
            String value = values.get(i) == null ? "" : values.get(i);
            boolean quote = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                    || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0;
            if (quote) {
                writer.write('"');
                writer.write(value.replace("\"", "\"\""));
                writer.write('"');
            } else {
                writer.write(value);
            }
        }
        writer.write("\r\n");
    }
}
