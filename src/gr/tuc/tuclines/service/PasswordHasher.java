package gr.tuc.tuclines.service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Κατακερματισμός κωδικών με PBKDF2-HMAC-SHA256 και τυχαίο salt (ΜΛΑ-05). Το bcrypt δεν περιλαμβάνεται στο JDK
 * και η εργασία δεν χρησιμοποιεί εξωτερικές βιβλιοθήκες· το PBKDF2 είναι ισοδύναμα ισχυρός, αργός αλγόριθμος.
 */
public final class PasswordHasher {
    private static final int ITERATIONS = 120_000;
    private static final SecureRandom RNG = new SecureRandom();
    private PasswordHasher() { }

    public static String hash(String password) {
        byte[] salt = new byte[16];
        RNG.nextBytes(salt);
        return "pbkdf2$" + ITERATIONS + "$" + Base64.getEncoder().encodeToString(salt) + "$" + Base64.getEncoder().encodeToString(derive(password, salt, ITERATIONS));
    }
    public static boolean verify(String password, String stored) {
        if (stored == null || !stored.startsWith("pbkdf2$")) return false;
        String[] p = stored.split("\\$");
        byte[] salt = Base64.getDecoder().decode(p[2]);
        byte[] expected = Base64.getDecoder().decode(p[3]);
        return MessageDigest.isEqual(expected, derive(password, salt, Integer.parseInt(p[1])));
    }
    private static byte[] derive(String pw, byte[] salt, int it) {
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(new PBEKeySpec(pw.toCharArray(), salt, it, 256)).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
