package gr.tuc.tuclines.sim;

import java.time.LocalDateTime;

/** Πηγή «τρέχουσας ώρας» του συστήματος. Υλοποιείται από το SimulationEngine (εικονικό ρολόι). */
@FunctionalInterface
public interface TimeSource {
    LocalDateTime now();
}
