package map;

public class Edge {

    private Location from;
    private Location to;
    private double distance;

    public enum Kind { MAPPED, POI_ACCESS, ESTIMATED_GAP }
    private final Kind kind;

    public Edge(Location from, Location to, double distance) {
        this(from, to, distance, Kind.MAPPED);
    }

    public Edge(Location from, Location to, double distance, Kind kind) {
        this.kind = kind;
        this.from = from;
        this.to = to;
        this.distance = distance;
    }

    public Kind getKind() {
        return kind;
    }

    public double getDistance() {
        return distance;
    }

    public Location getFrom() {
        return from;
    }

    public Location getTo() {
        return to;
    }
}