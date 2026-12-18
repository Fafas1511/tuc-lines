package gr.tuc.tuclines.integration;

/** Αρχεία παλιού προγράμματος από τον mock server (getLegacyExport). */
public class RemoteLegacyDataSource implements ILegacyDataSource {
    private final MockGateway gateway;
    public RemoteLegacyDataSource(MockGateway gateway) { this.gateway = gateway; }
    @Override public String read(String f) throws ServiceUnavailableException {
        return gateway.call("getLegacyExport " + f, c -> c.getLegacyExport(f), body -> {
            if (!body.startsWith("#TUCRES")) throw new IllegalArgumentException("λείπει η κεφαλίδα #TUCRES");
            if (!body.trim().endsWith("#EOF")) throw new IllegalArgumentException("κομμένο αρχείο (λείπει #EOF)");
            return body;
        });
    }
    @Override public String description() { return "mock server"; }
}
