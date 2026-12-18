package gr.tuc.tuclines.integration;

import gr.tuc.tuclines.config.CompanyConfig;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * [PATTERN: Factory Method – Creator] Ο PaymentController ζητά «τον πάροχο για τη μέθοδο X» ή «τον πάροχο Y»
 * (για επιστροφή στο αρχικό μέσο) και παίρνει IPaymentGateway, χωρίς να γνωρίζει τις concrete κλάσεις.
 * Νέος πάροχος = μία νέα κλάση και ένα register(), καμία αλλαγή στους controllers.
 */
public class PaymentAdapterFactory {
    private final Map<String, Supplier<IPaymentGateway>> creators = new LinkedHashMap<>();
    private final Map<String, IPaymentGateway> cache = new LinkedHashMap<>();

    public PaymentAdapterFactory(MockGateway gateway) {
        register(PelagosPayAdapter.NAME, () -> new PelagosPayAdapter(gateway));
        register(ErmisGateAdapter.NAME, () -> new ErmisGateAdapter(gateway));
    }

    public final synchronized void register(String provider, Supplier<IPaymentGateway> creator) {
        creators.put(provider, creator);
        cache.remove(provider);
    }

    /** Συγκεκριμένος πάροχος (π.χ. αυτός που έκανε την αρχική χρέωση). */
    public synchronized IPaymentGateway getAdapter(String provider) {
        Supplier<IPaymentGateway> c = creators.get(provider);
        if (c == null) throw new IllegalArgumentException("Άγνωστος πάροχος πληρωμών: " + provider);
        return cache.computeIfAbsent(provider, p -> c.get());
    }

    /**
     * Πάροχος για νέα πληρωμή: αποθηκευμένη κάρτα → ο πάροχος που την έκανε token· IRIS → όποιος υποστηρίζει IRIS·
     * νέα κάρτα → ο πάροχος καρτών που έχει επιλέξει ο διαχειριστής.
     */
    public IPaymentGateway forPayment(PaymentDetails d) {
        if (d.savedToken() != null) return getAdapter(PelagosPayAdapter.NAME);
        if ("WALLET".equals(d.method())) return getAdapter("WALLET");
        if ("IRIS".equals(d.method())) {
            for (String p : creators.keySet()) if (!"WALLET".equals(p) && getAdapter(p).supports("IRIS")) return getAdapter(p);
            throw new IllegalArgumentException("Κανένας πάροχος δεν υποστηρίζει IRIS");
        }
        IPaymentGateway g = getAdapter(CompanyConfig.getInstance().getCardPaymentProvider());
        if (!g.supports(d.method())) throw new IllegalArgumentException("Ο πάροχος " + g.name() + " δεν υποστηρίζει " + d.method());
        return g;
    }
    public Set<String> providers() { return creators.keySet(); }
}
