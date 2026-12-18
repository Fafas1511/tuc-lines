package gr.tuc.tuclines.event;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * [PATTERN: Observer – Subject] Όταν αλλάζει η κατάσταση ενός δρομολογίου ή μιας κράτησης, πολλά τμήματα πρέπει
 * να αντιδράσουν (ειδοποιήσεις επιβατών, δηλώσεις πωλήσεων στο Agency Service, ανανέωση οθονών, log προσομοίωσης).
 * Ο κώδικας που προκαλεί την αλλαγή δημοσιεύει ένα γεγονός και δεν γνωρίζει ποιοι το ακούν· νέο κανάλι ή οθόνη
 * προστίθεται με ένα subscribe, χωρίς αλλαγή στην επιχειρησιακή λογική.
 */
public class EventBus {
    private final List<DomainEventListener> listeners = new CopyOnWriteArrayList<>();

    public void subscribe(DomainEventListener l) { listeners.add(l); }
    public void unsubscribe(DomainEventListener l) { listeners.remove(l); }

    public void publish(DomainEvent e) {
        for (DomainEventListener l : listeners) {
            try {
                l.onEvent(e);
            } catch (RuntimeException ex) {
                // Ένας observer που αποτυγχάνει δεν πρέπει να ακυρώνει την επιχειρησιακή ενέργεια.
                System.err.println("Observer error on " + e.type() + ": " + ex);
            }
        }
    }
}
