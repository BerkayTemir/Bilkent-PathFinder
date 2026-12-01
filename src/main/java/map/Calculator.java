package map;

public class Calculator {
    public double realDistance(Location loc1, Location loc2) {
        final int R = 6371000;
        double lat1 = Math.toRadians(loc1.getLat());
        double lat2 = Math.toRadians(loc2.getLat());
        double deltaLat = Math.toRadians(loc2.getLat() - loc1.getLat());
        double deltaLon = Math.toRadians(loc2.getLon() - loc1.getLon());

        double a = Math.pow(Math.sin(deltaLat / 2), 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(deltaLon / 2), 2);

        return R * 2 * Math.asin(Math.sqrt(a));
    }
}