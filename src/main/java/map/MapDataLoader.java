package map;

import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.json.JSONArray;
import org.json.JSONObject;

public class MapDataLoader {
    private static CampusGraph cachedGraph;

    public CampusGraph loadBilkentMap() {
        synchronized (MapDataLoader.class) {
            return loadMapOnce();
        }
    }

    private CampusGraph loadMapOnce() {
        if (cachedGraph != null) {
            return cachedGraph;
        }

        Path mapFilePath = Paths.get("bilkent_map_data.json");
        String jsonData = "";

        CampusGraph campus = new CampusGraph();
        Calculator calc = new Calculator();
        Set<Long> surfaceNodes = new HashSet<>();
        Set<Long> unsafeGapNodes = new HashSet<>();
        List<Path2D.Double> buildingFootprints = new ArrayList<>();

        try {
            if (Files.exists(mapFilePath)) {
                System.out.println("Map is loading using Local File (bilkent_map_data.json)...");
                jsonData = Files.readString(mapFilePath);
            } else {
                System.out.println("Couldn't Find Local File. Map is loading from API...");

                String overpassQuery = "[out:json];(" +
                        "way[highway=footway](39.86,32.73,39.88,32.76);" +
                        "way[highway=path](39.86,32.73,39.88,32.76);" +
                        "way[highway=steps](39.86,32.73,39.88,32.76);" +
                        "way[highway=pedestrian](39.86,32.73,39.88,32.76);" +
                        "way[highway=crossing](39.86,32.73,39.88,32.76);" +
                        "way[highway=service](39.86,32.73,39.88,32.76);" +
                        "way[highway=residential](39.86,32.73,39.88,32.76);" +
                        "way[highway=unclassified](39.86,32.73,39.88,32.76);" +
                        "node[highway=bus_stop](39.86,32.73,39.88,32.76);" +
                        "node[amenity](39.86,32.73,39.88,32.76);" +
                        "way[building](39.86,32.73,39.88,32.76);" +
                        ");out body;>;out skel qt;";

                String encodedQuery = URLEncoder.encode(overpassQuery, StandardCharsets.UTF_8);
                String requestURL = "https://overpass-api.de/api/interpreter?data=" + encodedQuery;

                HttpRequest request = HttpRequest.newBuilder().timeout(java.time.Duration.ofSeconds(20))
                        .uri(URI.create(requestURL))
                        .header("User-Agent", "BilkentPathFinderApp/1.0 (Student CS102 Project)")
                        .GET()
                        .build();
                HttpClient client = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(8)).build();

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                jsonData = response.body();

                if (jsonData.startsWith("{")) {
                    Files.writeString(mapFilePath, jsonData);
                    System.out.println("Map data saved to local file successfully!");
                } else {
                    System.out.println("API ERROR MESSAGE:\n" + jsonData);
                    return campus;
                }
            }

            JSONObject jsonResponse = new JSONObject(jsonData);
            JSONArray elements = jsonResponse.getJSONArray("elements");

            for (int i = 0; i < elements.length(); i++) {
                JSONObject element = elements.getJSONObject(i);
                String type = element.getString("type");

                if (type.equals("node")) {
                    long id = element.getLong("id");
                    double lat = element.getDouble("lat");
                    double lon = element.getDouble("lon");
                    String name = "No Name";
                    LocationType locType = LocationType.PATH_NODE;

                    if (element.has("tags")) {
                        JSONObject tags = element.getJSONObject("tags");
                        if (tags.has("barrier") || restricted(tags)) unsafeGapNodes.add(id);
                        name = tags.optString("name", "No Name");
                        locType = determineType(tags);
                    }
                    campus.addLocation(new Location(id, lon, lat, name, locType));
                }
            }

            for (int i = 0; i < elements.length(); i++) {
                JSONObject element = elements.getJSONObject(i);
                String type = element.getString("type");

                if (type.equals("way")) {
                    if (!element.has("nodes")) {
                        continue;
                    }
                    JSONArray nodes = element.getJSONArray("nodes");
                    JSONObject tags = element.optJSONObject("tags");

                    if (tags != null && tags.has("building")) {
                        Path2D.Double footprint = footprint(campus, nodes);
                        if (footprint != null) buildingFootprints.add(footprint);
                    }
                    if (tags != null && tags.has("highway")) {
                        boolean walkable = !restricted(tags)
                                && !Set.of("motorway", "motorway_link", "trunk", "trunk_link")
                                        .contains(tags.optString("highway"));
                        boolean surface = walkable
                                && "0".equals(tags.optString("layer", "0"))
                                && "no".equals(tags.optString("bridge", "no"))
                                && "no".equals(tags.optString("tunnel", "no"));
                        for (int j = 0; j < nodes.length(); j++) {
                            if (surface) surfaceNodes.add(nodes.getLong(j));
                            else unsafeGapNodes.add(nodes.getLong(j));
                        }
                        if (!walkable) continue;
                        for (int j = 0; j < nodes.length() - 1; j++) {
                            long fromId = nodes.getLong(j);
                            long toId = nodes.getLong(j + 1);

                            Location fromNode = campus.getLocation(fromId);
                            Location toNode = campus.getLocation(toId);

                            if (fromNode != null && toNode != null) {
                                double realDist = calc.realDistance(fromNode, toNode);
                                campus.addEdge(fromNode, toNode, realDist);
                            }
                        }
                    } else if (tags != null) {
                        LocationType locType = determineType(tags);
                        if (locType != LocationType.PATH_NODE) {
                            double sumLat = 0, sumLon = 0;
                            int count = 0;
                            for (int j = 0; j < nodes.length(); j++) {
                                Location corner = campus.getLocation(nodes.getLong(j));
                                if (corner != null) {
                                    sumLat += corner.getLat();
                                    sumLon += corner.getLon();
                                    count++;
                                }
                            }
                            long wayId = element.getLong("id");
                            if (count > 0 && campus.getLocation(wayId) == null) {
                                String name = tags.optString("name", "Unnamed Building");
                                Location buildingPoi = new Location(wayId, sumLon / count, sumLat / count, name, locType);
                                campus.addLocation(buildingPoi);
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("ERROR: " + e.getMessage());
            return new CampusGraph();
        }

        surfaceNodes.removeAll(unsafeGapNodes);
        int gaps = campus.connectShortGaps(calc, surfaceNodes,
                (a, b) -> clearOfBuildings(a, b, buildingFootprints));
        System.out.println("Short unverified gap candidates: " + gaps);
        campus.connectPOIsToPaths(calc, surfaceNodes);
        cachedGraph = campus;
        return campus;
    }

    private static boolean restricted(JSONObject tags) {
        String foot = tags.optString("foot");
        if (Set.of("no", "private", "use_sidepath").contains(foot)) return true;
        return Set.of("no", "private").contains(tags.optString("access"))
                && !Set.of("yes", "designated", "permissive").contains(foot);
    }

    private static Path2D.Double footprint(CampusGraph campus, JSONArray nodes) {
        if (nodes.length() < 4 || nodes.getLong(0) != nodes.getLong(nodes.length() - 1)) return null;
        Path2D.Double polygon = new Path2D.Double();
        for (int i = 0; i < nodes.length(); i++) {
            Location loc = campus.getLocation(nodes.getLong(i));
            if (loc == null) return null;
            if (i == 0) polygon.moveTo(loc.getLon(), loc.getLat());
            else polygon.lineTo(loc.getLon(), loc.getLat());
        }
        polygon.closePath();
        return polygon;
    }

    private static boolean clearOfBuildings(Location a, Location b, List<Path2D.Double> buildings) {
        Line2D.Double line = new Line2D.Double(a.getLon(), a.getLat(), b.getLon(), b.getLat());
        for (Path2D.Double building : buildings) {
            if (!line.intersects(building.getBounds2D())) continue;
            if (building.contains(line.getP1()) || building.contains(line.getP2())) return false;
            // Polygon edges are all straight lines; reject even a touching candidate.
            java.awt.geom.PathIterator it = building.getPathIterator(null);
            double[] point = new double[6];
            double firstX = 0, firstY = 0, lastX = 0, lastY = 0;
            while (!it.isDone()) {
                int kind = it.currentSegment(point);
                if (kind == java.awt.geom.PathIterator.SEG_MOVETO) {
                    firstX = lastX = point[0];
                    firstY = lastY = point[1];
                } else {
                    double x = kind == java.awt.geom.PathIterator.SEG_CLOSE ? firstX : point[0];
                    double y = kind == java.awt.geom.PathIterator.SEG_CLOSE ? firstY : point[1];
                    if (line.intersectsLine(lastX, lastY, x, y)) return false;
                    lastX = x;
                    lastY = y;
                }
                it.next();
            }
        }
        return true;
    }

    private LocationType determineType(JSONObject tags) {
        if (tags == null || tags.isEmpty()) {
            return LocationType.PATH_NODE;
        }
        if (tags.has("amenity")) {
            String amenity = tags.getString("amenity");
            if (amenity.equals("cafe") || amenity.equals("restaurant")
                    || amenity.equals("fast_food") || amenity.equals("food_court") || amenity.equals("cafeteria")) {
                return LocationType.CAFE_DINING;
            }
            if (amenity.equals("library")) {
                return LocationType.LIBRARY;
            }
            if (amenity.equals("smoking_area")) {
                return LocationType.SMOKING_AREA;
            }
        }

        if (tags.has("highway")) {
            String highway = tags.getString("highway");
            if (highway.equals("bus_stop")) {
                return LocationType.RING_STOP;
            }
        }

        if (tags.has("building")) {
            String bldg = tags.getString("building").toLowerCase();
            String name = tags.optString("name", "").toLowerCase();
            if (bldg.equals("dormitory") || name.contains("yurt") || name.contains("dorm")) {
                return LocationType.DORM;
            }
            return LocationType.ACADEMIC_BUILDING;
        }

        if (tags.has("name")) {
            return LocationType.OTHER;
        }

        return LocationType.PATH_NODE;
    }
}