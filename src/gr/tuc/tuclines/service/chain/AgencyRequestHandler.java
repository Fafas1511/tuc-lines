package gr.tuc.tuclines.service.chain;

/**
 * [PATTERN: Chain of Responsibility – Handler] Κάθε αίτημα πρακτορείου περνά από μια σειρά ελέγχων (πρακτορείο,
 * δρομολόγιο, περιεχόμενο, διαθεσιμότητα, πιστωτικό όριο...). Κάθε κρίκος ελέγχει ένα πράγμα και είτε απορρίπτει
 * με συγκεκριμένη αιτιολογία είτε προωθεί στον επόμενο. Οι αλυσίδες συναρμολογούνται ανά τύπο αιτήματος στον
 * AgencyRequestProcessor· νέος κανόνας = νέος κρίκος, χωρίς αλλαγή στους υπόλοιπους.
 */
public abstract class AgencyRequestHandler {
    private AgencyRequestHandler next;

    public AgencyRequestHandler linkWith(AgencyRequestHandler next) {
        this.next = next;
        return next;
    }

    public final void handle(AgencyRequestContext ctx) {
        String reason = check(ctx);
        if (reason != null) throw new RequestRejected(reason);
        if (next != null) next.handle(ctx);
    }

    /** @return αιτιολογία απόρριψης ή null για συνέχεια. */
    protected abstract String check(AgencyRequestContext ctx);

    /** Συναρμολόγηση αλυσίδας από κρίκους. */
    public static AgencyRequestHandler chain(AgencyRequestHandler first, AgencyRequestHandler... rest) {
        AgencyRequestHandler cur = first;
        for (AgencyRequestHandler h : rest) cur = cur.linkWith(h);
        return first;
    }
}
