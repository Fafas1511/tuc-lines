package gr.tuc.tuclines.model;

/** «entity» Λιμάνι (LIMENES.DAT). */
public class Port {
    private String portCode, name, island;
    private boolean active = true;

    public Port(String portCode, String name, String island) { this.portCode = portCode; this.name = name; this.island = island; }
    public String getPortCode() { return portCode; }
    public String getName() { return name; }
    public void setName(String n) { name = n; }
    public String getIsland() { return island; }
    public void setIsland(String i) { island = i; }
    public boolean isActive() { return active; }
    public void setActive(boolean a) { active = a; }
    @Override public String toString() { return name + " (" + portCode + ")"; }
}
