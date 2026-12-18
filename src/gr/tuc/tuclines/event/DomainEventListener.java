package gr.tuc.tuclines.event;

/** [PATTERN: Observer – Observer] */
@FunctionalInterface
public interface DomainEventListener {
    void onEvent(DomainEvent e);
}
