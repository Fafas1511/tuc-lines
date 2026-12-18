package gr.tuc.tuclines.integration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Αρχεία παλιού προγράμματος από τοπικό φάκελο (π.χ. data/legacy) – εναλλακτική όταν ο server δεν είναι διαθέσιμος. */
public class LocalLegacyDataSource implements ILegacyDataSource {
    private final Path dir;
    public LocalLegacyDataSource(Path dir) { this.dir = dir; }
    @Override public String read(String f) throws ServiceUnavailableException {
        try {
            return Files.readString(dir.resolve(f), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ServiceUnavailableException("Δεν βρέθηκε " + dir.resolve(f), false);
        }
    }
    @Override public String description() { return dir.toString(); }
}
