package model;

public class FavoritePlace {
    private long locationId;
    private String name;
    private String customNote;
    private String type;
    private double lat;
    private double lon;

    public FavoritePlace() {
    }

    public FavoritePlace(long locationId, String name, String customNote, String type, double lat, double lon) {
        this.locationId = locationId;
        this.name = name;
        this.customNote = customNote;
        this.type = type;
        this.lat = lat;
        this.lon = lon;
    }

    public long getLocationId() { return locationId; }
    public String getName() { return name; }
    public String getCustomNote() { return customNote; }
    public String getType() { return type; }
    public double getLat() { return lat; }
    public double getLon() { return lon; }
}