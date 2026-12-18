package gr.tuc.tuclines.app;

import gr.tuc.tuclines.ui.MainFrame;

import javax.swing.SwingUtilities;
import java.nio.file.Path;

/** Σημείο εκκίνησης: java -cp out:lib/tucmock-client.jar gr.tuc.tuclines.app.Main */
public final class Main {
    private Main() { }

    public static void main(String[] args) {
        AppServices services = Bootstrap.start(Path.of("config", "app.properties"));
        if (args.length > 0 && "--headless".equals(args[0])) return;
        SwingUtilities.invokeLater(() -> new MainFrame(services).setVisible(true));
    }
}
