package gr.tuc.tuclines.integration;

import gr.tuc.tuclines.model.NotificationChannel;

/** [PATTERN: Object Adapter – Target] Αποστολή μηνύματος σε κανάλι. */
public interface INotificationGateway {
    boolean send(String recipient, NotificationChannel channel, String body);
}
