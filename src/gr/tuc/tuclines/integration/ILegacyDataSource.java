package gr.tuc.tuclines.integration;

/** Πηγή αρχείων TUCRES του παλιού προγράμματος (mock server ή τοπικός φάκελος). */
public interface ILegacyDataSource {
    String read(String fileName) throws ServiceUnavailableException;
    String description();
}
