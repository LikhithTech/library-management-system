import database.DatabaseInitializer;
import database.DatasetImporter;
import database.DatasetImporter.ImportResult;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;

/**
 * Imports the Goodreads CSV into the configured SQLite catalogue.
 */
public final class ImportDataset {
    private ImportDataset() {
    }

    public static void main(String[] args) {
        try {
            Path csvFile = args.length > 0 ? Path.of(args[0]) : Path.of("dataset", "books.csv");
            DatabaseInitializer.initialize();
            ImportResult result = DatasetImporter.importBooks(csvFile);
            System.out.printf("Dataset import finished. Imported: %d; skipped: %d.%n",
                    result.imported(), result.skipped());
        } catch (IOException | SQLException | IllegalArgumentException exception) {
            System.err.println("Dataset import failed: " + exception.getMessage());
            System.exit(1);
        }
    }
}
