package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.Booking;

import javax.swing.*;
import java.awt.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Πληρωμή μιας κράτησης που περιμένει πληρωμή, από «Οι κρατήσεις μου» (το ίδιο PaymentPanel με τον οδηγό κράτησης). */
public class PaymentDialog extends JDialog {
    private boolean paid;

    public PaymentDialog(Window owner, AppServices s, String customerId, Booking booking) {
        super(owner, "Πληρωμή κράτησης " + booking.getBookingCode(), ModalityType.APPLICATION_MODAL);
        PaymentPanel panel = new PaymentPanel(s, customerId, booking, b -> {
            paid = true;
            setContentPane(BookingWizard.confirmation(s, b, this::dispose));
            revalidate();
        }, this::dispose);
        setContentPane(panel);
        setSize(1060, 560);
        setLocationRelativeTo(owner);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { panel.stop(); }
        });
    }
    public boolean isPaid() { return paid; }

    static void saveTickets(Component parent, String code, String text) {
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new java.io.File("e-tickets-" + code + ".txt"));
        if (fc.showSaveDialog(parent) == JFileChooser.APPROVE_OPTION)
            Ui.act(parent, () -> {
                try { Files.writeString(fc.getSelectedFile().toPath(), text, StandardCharsets.UTF_8); Ui.info(parent, "Αποθηκεύτηκε: " + fc.getSelectedFile()); }
                catch (java.io.IOException ex) { throw new IllegalStateException(ex.getMessage()); }
            });
    }
}
