package gr.tuc.tuclines.dao;

import gr.tuc.plh302.mock.SimpleJson;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * [PATTERN: Data Access Object – concrete] Υλοποίηση DAO πάνω σε ένα αρχείο JSON ανά συλλογή.
 * Τα δεδομένα κρατιούνται στη μνήμη· το {@link #flush()} γράφει ατομικά (προσωρινό αρχείο + move),
 * ώστε μια διακοπή να μην αφήνει μισογραμμένο αρχείο. Η πρόσβαση συγχρονίζεται από το {@link DataStore}.
 */
public class JsonFileDao<T> implements Dao<T> {
    protected final Path file;
    protected final Codec<T> codec;
    protected final Map<String, T> items = new LinkedHashMap<>();
    private boolean dirty;

    public JsonFileDao(Path file, Codec<T> codec) {
        this.file = file;
        this.codec = codec;
        load();
    }

    @SuppressWarnings("unchecked")
    public final void load() {
        items.clear();
        dirty = false;
        if (!Files.exists(file)) return;
        try {
            Object root = SimpleJson.parse(Files.readString(file, StandardCharsets.UTF_8));
            if (root instanceof List<?> l) {
                for (Object o : l) {
                    T e = codec.fromJson((Map<String, Object>) o);
                    items.put(codec.id(e), e);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Αδυναμία ανάγνωσης " + file, e);
        }
    }

    public void flush() {
        if (!dirty) return;
        List<Object> out = new ArrayList<>();
        for (T e : items.values()) out.add(codec.toJson(e));
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(tmp, SimpleJson.write(out), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (IOException e) {
            throw new UncheckedIOException("Αδυναμία εγγραφής " + file, e);
        }
    }

    public boolean isDirty() { return dirty; }
    protected void markDirty() { dirty = true; }

    @Override public Optional<T> find(String id) { return Optional.ofNullable(id == null ? null : items.get(id)); }
    @Override public List<T> findAll() { return new ArrayList<>(items.values()); }
    @Override public List<T> findWhere(Predicate<T> p) { return items.values().stream().filter(p).toList(); }
    @Override public void save(T e) { items.put(codec.id(e), e); dirty = true; }
    @Override public void delete(String id) { if (items.remove(id) != null) dirty = true; }
    @Override public int count() { return items.size(); }
    public void clear() { items.clear(); dirty = true; }
}
