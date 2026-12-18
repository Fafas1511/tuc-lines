package gr.tuc.tuclines.model;

import java.time.LocalDateTime;

/** «entity» Ειδοποίηση που στάλθηκε (audit log, FR-NOTIF-05). Αμετάβλητη. */
public record NotificationRecord(String notificationId, LocalDateTime sentAt, String customerId, String agencyCode,
                                 String recipientAddress, NotificationChannel channel, String tripId, String bookingCode,
                                 String messageBody) { }
