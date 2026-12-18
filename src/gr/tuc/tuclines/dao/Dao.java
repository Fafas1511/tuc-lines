package gr.tuc.tuclines.dao;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * [PATTERN: Data Access Object] Γενική διεπαφή πρόσβασης σε δεδομένα. Οι controllers δεν γνωρίζουν
 * ότι η αποθήκευση γίνεται σε αρχεία JSON· μια μετάβαση σε CSV ή βάση αλλάζει μόνο τις υλοποιήσεις DAO.
 */
public interface Dao<T> {
    Optional<T> find(String id);
    List<T> findAll();
    List<T> findWhere(Predicate<T> p);
    void save(T entity);
    void delete(String id);
    int count();
}
