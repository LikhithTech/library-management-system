import database.DatabaseInitializer;
import views.LoginFrame;

import javax.swing.SwingUtilities;
import javax.swing.JOptionPane;
import java.sql.SQLException;

/**
 * Starts the library application and initializes the SQLite database.
 */
public class Main {
    public static void main(String[] args) {
        try {
            DatabaseInitializer.initialize();
            LoginFrame.installLookAndFeel();

            SwingUtilities.invokeLater(() -> {
                LoginFrame loginFrame = new LoginFrame();
                loginFrame.setVisible(true);
            });
        } catch (SQLException exception) {
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null,
                    "Database initialization failed:\n" + exception.getMessage(),
                    "Startup Error", JOptionPane.ERROR_MESSAGE));
        }
    }
}
