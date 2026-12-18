package gr.tuc.tuclines.dao;

import java.util.Map;

/** Μετατροπή μιας οντότητας από/προς JSON αντικείμενο. */
public interface Codec<T> {
    String id(T entity);
    Map<String, Object> toJson(T entity);
    T fromJson(Map<String, Object> json);
}
