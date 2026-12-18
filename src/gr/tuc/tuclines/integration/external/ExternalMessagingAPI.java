package gr.tuc.tuclines.integration.external;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Adaptee: προσομοίωση gateway Email/SMS. Τα μηνύματα δεν αποστέλλονται πραγματικά· γράφονται στο outbox.log
 * (οι ειδοποιήσεις «καταγράφονται και εμφανίζονται στις διεπαφές», βασικές προδιαγραφές).
 */
public class ExternalMessagingAPI {
    private final Path outbox;
    public ExternalMessagingAPI(Path outbox) { this.outbox = outbox; }

    public synchronized int dispatch(String transport, String to, String text) {
        try {
            Files.createDirectories(outbox.getParent());
            Files.writeString(outbox, "[" + transport + "] to=" + to + " | " + text.replace('\n', ' ') + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return 202;
        } catch (IOException e) {
            return 503;
        }
    }
}
