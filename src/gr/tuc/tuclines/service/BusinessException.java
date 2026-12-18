package gr.tuc.tuclines.service;

/** Παραβίαση επιχειρησιακού κανόνα – το μήνυμα εμφανίζεται αυτούσιο στον χρήστη. */
public class BusinessException extends RuntimeException {
    public BusinessException(String message) { super(message); }
}
