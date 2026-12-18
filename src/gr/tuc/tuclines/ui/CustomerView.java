package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;

import javax.swing.*;
import java.awt.*;

/** Οθόνες πελάτη: Αναζήτηση, Οι κρατήσεις μου, Θυρίδα Μηνυμάτων, Το προφίλ μου (UC-01..09). */
public class CustomerView extends JPanel implements MainFrame.Refreshable {
    private final JTabbedPane tabs = new JTabbedPane();
    private final SearchPanel search;
    private MyBookingsPanel bookings;
    private InboxPanel inbox;

    public CustomerView(AppServices s, MainFrame frame, String customerId) {
        super(new BorderLayout());
        search = new SearchPanel(s, frame, customerId);
        tabs.addTab("Αναζήτηση Δρομολογίων", search);
        if (customerId != null) {
            bookings = new MyBookingsPanel(s, customerId);
            inbox = new InboxPanel(s, customerId);
            tabs.addTab("Οι κρατήσεις μου", bookings);
            tabs.addTab("Θυρίδα Μηνυμάτων", inbox);
            tabs.addTab("Το προφίλ μου", new ProfilePanel(s, customerId));
            tabs.addChangeListener(e -> refresh());
            search.setOnShowBookings(() -> tabs.setSelectedIndex(1));
        }
        add(tabs, BorderLayout.CENTER);
    }
    /** Συνέχεια κράτησης μετά από σύνδεση μέσα από την αναζήτηση. */
    public void continueBooking(SearchPanel.Criteria c, gr.tuc.tuclines.model.Trip trip, int passengers, int vehicles) {
        tabs.setSelectedIndex(0);
        search.apply(c);
        SwingUtilities.invokeLater(() -> search.openWizard(trip, passengers, vehicles));
    }
    public JTabbedPane tabs() { return tabs; }

    @Override public void refresh() {
        Component c = tabs.getSelectedComponent();
        if (c instanceof MainFrame.Refreshable r) r.refresh();
    }
}
