package gr.tuc.tuclines.integration;

import gr.tuc.tuclines.model.WeatherBulletin;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * [PATTERN: Object Adapter – Adapter] Εναλλακτικός πάροχος (ΕΜΥ): XML με ελληνικές ετικέτες, ώρες dd/MM/yyyy HH:mm.
 * Η αλλαγή παρόχου είναι ρύθμιση του διαχειριστή· η πολιτική καιρού δεν αλλάζει καθόλου (ΜΛΑ-09).
 */
public class EmyWeatherAdapter implements IWeatherService {
    private static final DateTimeFormatter F = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private final MockGateway gateway;

    public EmyWeatherAdapter(MockGateway gateway) { this.gateway = gateway; }

    @Override public String providerName() { return "ΕΜΥ"; }

    @Override public Result fetchBulletins(LocalDateTime from, LocalDateTime to) throws ServiceUnavailableException {
        Document doc = gateway.call("ΕΜΥ getHnmsDeltia", c -> c.getHnmsDeltia(F.format(from), F.format(to)), EmyWeatherAdapter::parseXml);
        List<WeatherBulletin> ok = new ArrayList<>();
        List<String> bad = new ArrayList<>();
        NodeList nl = doc.getElementsByTagName("deltio");
        for (int i = 0; i < nl.getLength(); i++) {
            Element e = (Element) nl.item(i);
            try {
                String eidos = e.getAttribute("eidos");
                WeatherBulletin.Kind kind = switch (eidos) {
                    case "APAGOREYSI_APOPLOY" -> WeatherBulletin.Kind.DEPARTURE_BAN;
                    case "PROGNOSI_ANEMOY" -> WeatherBulletin.Kind.WIND_FORECAST;
                    default -> throw new IllegalArgumentException("άγνωστο eidos " + eidos);
                };
                String mp = e.getAttribute("mpofor");
                ok.add(new WeatherBulletin(reqAttr(e, "kodikos"), reqAttr(e, "limani"),
                        t(e, "ekdosi"), kind, t(e, "isxys_apo"), t(e, "isxys_eos"), mp.isBlank() ? null : Integer.valueOf(mp.trim()),
                        MeteoSubWeatherAdapter.blankToNull(e.getAttribute("antikathista")), providerName(), to));
            } catch (RuntimeException ex) {
                bad.add(e.getAttribute("kodikos") + ": " + ex.getMessage());
            }
        }
        return new Result(ok, bad);
    }
    private static String reqAttr(Element e, String a) {
        String v = e.getAttribute(a);
        if (v == null || v.isBlank()) throw new IllegalArgumentException("λείπει " + a);
        return v.trim();
    }
    private static LocalDateTime t(Element e, String a) {
        String s = e.getAttribute(a);
        return s.isBlank() ? null : LocalDateTime.parse(s.trim(), F);
    }
    private static Document parseXml(String body) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            javax.xml.parsers.DocumentBuilder db = f.newDocumentBuilder();
            db.setErrorHandler(null);   // τα σφάλματα χειρίζονται ως «άκυρη απάντηση», όχι εκτύπωση στην κονσόλα
            Document d = db.parse(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
            if (!"deltia".equals(d.getDocumentElement().getTagName())) throw new IllegalArgumentException("δεν είναι <deltia>");
            return d;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("άκυρο XML: " + e.getMessage());
        }
    }
}
