package gr.tuc.tuclines.service.policy;

import gr.tuc.tuclines.config.CompanyConfig;

/** Επιλογή της ενεργής στρατηγικής από τη ρύθμιση του CompanyConfig. */
public final class Policies {
    private Policies() { }
    public static final String[] REFUND = {"STANDARD", "FLEXIBLE"};
    public static final String[] WEATHER = {"DELAY_THEN_CANCEL", "STRICT_CANCEL"};
    public static final String[] PRIORITY = {"FIFO", "MAJOR_FIRST", "NEAREST_DEPARTURE"};

    public static RefundPolicy refund() {
        return "FLEXIBLE".equals(CompanyConfig.getInstance().getRefundPolicy()) ? new FlexibleRefundPolicy() : new StandardRefundPolicy();
    }
    public static WeatherPolicy weather() {
        return "STRICT_CANCEL".equals(CompanyConfig.getInstance().getWeatherPolicy()) ? new StrictCancelWeatherPolicy() : new DelayThenCancelWeatherPolicy();
    }
    public static AgencyPriorityPolicy priority() {
        return switch (CompanyConfig.getInstance().getAgencyPriorityRule()) {
            case "MAJOR_FIRST" -> AgencyPriorityPolicy.MAJOR_AGENCIES_FIRST;
            case "NEAREST_DEPARTURE" -> AgencyPriorityPolicy.NEAREST_DEPARTURE_FIRST;
            default -> AgencyPriorityPolicy.FIFO;
        };
    }
}
