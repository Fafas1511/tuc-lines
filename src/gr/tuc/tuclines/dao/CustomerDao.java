package gr.tuc.tuclines.dao;

import gr.tuc.tuclines.model.Customer;

import java.nio.file.Path;
import java.util.Optional;

public class CustomerDao extends JsonFileDao<Customer> {
    public CustomerDao(Path file) { super(file, Codecs.CUSTOMER); }
    public Optional<Customer> findByEmail(String email) {
        return items.values().stream().filter(c -> c.getEmail() != null && c.getEmail().equalsIgnoreCase(email.trim())).findFirst();
    }
}
