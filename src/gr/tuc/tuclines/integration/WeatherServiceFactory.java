package gr.tuc.tuclines.integration;

/** Επιλογή adapter καιρού σύμφωνα με τη ρύθμιση του διαχειριστή (METEOSUB ή EMY). */
public final class WeatherServiceFactory {
    private WeatherServiceFactory() { }
    public static IWeatherService create(String provider, MockGateway gw) {
        return "EMY".equalsIgnoreCase(provider) ? new EmyWeatherAdapter(gw) : new MeteoSubWeatherAdapter(gw);
    }
}
