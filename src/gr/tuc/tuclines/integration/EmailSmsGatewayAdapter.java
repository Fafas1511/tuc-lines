package gr.tuc.tuclines.integration;

import gr.tuc.tuclines.integration.external.ExternalMessagingAPI;
import gr.tuc.tuclines.model.NotificationChannel;

/**
 * [PATTERN: Object Adapter – Adapter] Email/SMS μέσω του εξωτερικού gateway. Το IN_APP δεν χρειάζεται εξωτερική
 * αποστολή: η ειδοποίηση εμφανίζεται στη «Θυρίδα Μηνυμάτων» από την εγγραφή NotificationRecord.
 */
public class EmailSmsGatewayAdapter implements INotificationGateway {
    private final ExternalMessagingAPI messagingApi;
    public EmailSmsGatewayAdapter(ExternalMessagingAPI api) { this.messagingApi = api; }

    @Override public boolean send(String recipient, NotificationChannel channel, String body) {
        return switch (channel) {
            case IN_APP -> true;
            case EMAIL -> messagingApi.dispatch("SMTP", recipient, body) == 202;
            case SMS -> messagingApi.dispatch("SMS", recipient, body.length() > 160 ? body.substring(0, 157) + "..." : body) == 202;
        };
    }
}
