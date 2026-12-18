package gr.tuc.tuclines.dao;

import java.nio.file.Path;

/**
 * DAO μόνο-προσθήκης για το καθολικό και τις ειδοποιήσεις: δεν επιτρέπει διαγραφή ή αντικατάσταση
 * υπάρχουσας εγγραφής (BR-12, ΜΛΑ-06). Διόρθωση = νέα εγγραφή αντιλογισμού.
 */
public class AppendOnlyDao<T> extends JsonFileDao<T> {
    public AppendOnlyDao(Path file, Codec<T> codec) { super(file, codec); }

    @Override public void save(T e) {
        String id = codec.id(e);
        if (items.containsKey(id)) throw new UnsupportedOperationException("Οι εγγραφές του " + file.getFileName() + " δεν τροποποιούνται");
        super.save(e);
    }
    @Override public void delete(String id) {
        throw new UnsupportedOperationException("Οι εγγραφές του " + file.getFileName() + " δεν διαγράφονται");
    }
    @Override public void clear() {
        throw new UnsupportedOperationException("Οι εγγραφές του " + file.getFileName() + " δεν διαγράφονται");
    }
}
