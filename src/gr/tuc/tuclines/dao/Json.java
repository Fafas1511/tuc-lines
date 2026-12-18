package gr.tuc.tuclines.dao;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Βοηθητικές μετατροπές από/προς τους τύπους του SimpleJson (Map, List, String, Long, Double, Boolean). */
public final class Json {
    private Json() { }

    public static Map<String, Object> obj() { return new LinkedHashMap<>(); }

    public static String str(Map<String, ?> m, String k) {
        Object v = m.get(k);
        return v == null ? null : v.toString();
    }
    public static int integer(Map<String, ?> m, String k, int def) {
        Object v = m.get(k);
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s && !s.isBlank()) return Integer.parseInt(s.trim());
        return def;
    }
    public static Integer integerOrNull(Map<String, ?> m, String k) {
        Object v = m.get(k);
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s && !s.isBlank()) return Integer.parseInt(s.trim());
        return null;
    }
    public static boolean bool(Map<String, ?> m, String k) {
        Object v = m.get(k);
        return v instanceof Boolean b ? b : v != null && Boolean.parseBoolean(v.toString());
    }
    public static BigDecimal dec(Map<String, ?> m, String k) {
        Object v = m.get(k);
        if (v == null) return null;
        return new BigDecimal(v.toString()).setScale(2, java.math.RoundingMode.HALF_UP);
    }
    public static LocalDateTime dt(Map<String, ?> m, String k) {
        String s = str(m, k);
        return s == null || s.isBlank() ? null : LocalDateTime.parse(s);
    }
    public static LocalDate date(Map<String, ?> m, String k) {
        String s = str(m, k);
        return s == null || s.isBlank() ? null : LocalDate.parse(s);
    }
    public static LocalTime time(Map<String, ?> m, String k) {
        String s = str(m, k);
        return s == null ? null : LocalTime.parse(s);
    }
    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Map<String, ?> m, String k) {
        Object v = m.get(k);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> list(Map<String, ?> m, String k) {
        Object v = m.get(k);
        List<Map<String, Object>> r = new ArrayList<>();
        if (v instanceof List<?> l) for (Object o : l) if (o instanceof Map) r.add((Map<String, Object>) o);
        return r;
    }
    public static String s(Object o) { return o == null ? null : o.toString(); }
    /** BigDecimal γράφεται ως αριθμός (Double) για συμβατότητα με το SimpleJson. */
    public static Object num(BigDecimal d) { return d == null ? null : d.doubleValue(); }
}
