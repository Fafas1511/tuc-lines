package gr.tuc.tuclines.ui;

import gr.tuc.tuclines.app.AppServices;
import gr.tuc.tuclines.model.NotificationRecord;

import javax.swing.*;
import java.awt.*;

/** «Θυρίδα Μηνυμάτων»: ιστορικό ειδοποιήσεων του πελάτη (FR-NOTIF-06, UC-09). */
public class InboxPanel extends JPanel implements MainFrame.Refreshable {
    private final AppServices s;
    private final String customerId;
    private final Ui.Model model = new Ui.Model("Ημ/νία", "Κανάλι", "Παραλήπτης", "Κράτηση", "Μήνυμα");
    private final JTable table = Ui.table(model);
    private final JTextArea body = new JTextArea(5, 80);

    public InboxPanel(AppServices s, String customerId) {
        super(new BorderLayout(8, 8));
        this.s = s; this.customerId = customerId;
        body.setLineWrap(true); body.setWrapStyleWord(true); body.setEditable(false);
        table.getSelectionModel().addListSelectionListener(e -> {
            Object r = model.ref(table);
            if (r instanceof NotificationRecord n) body.setText(n.messageBody());
        });
        add(Ui.title("Θυρίδα Μηνυμάτων"), BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        add(new JScrollPane(body), BorderLayout.SOUTH);
        refresh();
    }
    @Override public void refresh() {
        model.clear();
        for (NotificationRecord n : s.profile.inbox(customerId))
            model.add(n, Ui.dt(n.sentAt()), n.channel().name(), n.recipientAddress(), n.bookingCode() == null ? "" : n.bookingCode(), n.messageBody());
        model.done();
    }
}
