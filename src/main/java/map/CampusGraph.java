package map;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BiPredicate;

public class CampusGraph {
    private Map<Long, Location> locations;
    private Map<Location, List<Edge>> edges;

    public CampusGraph() {
        locations = new HashMap<>();
        edges = new HashMap<>();
    }

    public Map<Long, Location> getLocations() {
        return locations;
    }

    public Map<Location, List<Edge>> getEdges() {
        return edges;
    }

    public void addLocation(Location location) {
        locations.put(location.getId(), location);
        edges.putIfAbsent(location, new ArrayList<>());
    }

    public Location getLocation(long id) {
        return locations.get(id);
    }

    public void addEdge(Location from, Location to, double distance) {
        addEdge(from, to, distance, Edge.Kind.MAPPED);
    }

    private void addEdge(Location from, Location to, double distance, Edge.Kind kind) {
        if (from == null || to == null || from == to || !edges.containsKey(from)
                || !edges.containsKey(to) || !Double.isFinite(distance) || distance < 0) {
            return;
        }
        if (getEdge(from, to) != null) return;
        edges.get(from).add(new Edge(from, to, distance, kind));
        edges.get(to).add(new Edge(to, from, distance, kind));
    }

    public Edge getEdge(Location from, Location to) {
        for (Edge edge : edges.getOrDefault(from, Collections.emptyList())) {
            if (edge.getTo() == to) return edge;
        }
        return null;
    }

    public int countSegments(List<Location> path, Edge.Kind kind) {
        int count = 0;
        for (int i = 1; i < path.size(); i++) {
            Edge edge = getEdge(path.get(i - 1), path.get(i));
            if (edge != null && edge.getKind() == kind) count++;
        }
        return count;
    }

    public List<Edge> getNeighbours(Location location) {
        return edges.get(location);
    }

    public List<Location> getNamedPOIs() {
        List<Location> result = new ArrayList<>();
        for (Location loc : locations.values()) {
            if (loc.getType() != LocationType.PATH_NODE
                    && loc.getName() != null
                    && !loc.getName().equals("No Name")
                    && !loc.getName().equals("Unnamed Building")) {
                result.add(loc);
            }
        }
        result.sort(Comparator.comparing(Location::getName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    private static final double MAX_GAP_METERS = 15.0;
    private static final double MAX_ACCESS_METERS = 80.0;

    // Only called before POI attachment. Gaps remain explicitly unverified.
    public int connectShortGaps(Calculator calc, Set<Long> surfaceNodes,
            BiPredicate<Location, Location> clearOfBuildings) {
        Map<Location, Integer> components = new HashMap<>();
        List<Location> endpoints = new ArrayList<>();
        int component = 0;
        for (Location loc : locations.values()) {
            List<Edge> links = edges.get(loc);
            if (links.isEmpty()) continue;
            if (links.size() == 1 && surfaceNodes.contains(loc.getId())) endpoints.add(loc);
            if (components.containsKey(loc)) continue;
            component++;
            ArrayDeque<Location> queue = new ArrayDeque<>();
            queue.add(loc);
            components.put(loc, component);
            while (!queue.isEmpty()) {
                for (Edge edge : edges.get(queue.remove())) {
                    Location next = edge.getTo();
                    if (!components.containsKey(next)) {
                        components.put(next, component);
                        queue.add(next);
                    }
                }
            }
        }
        endpoints.sort(Comparator.comparingLong(Location::getId));
        int count = 0;
        for (int i = 0; i < endpoints.size(); i++) {
            Location a = endpoints.get(i);
            for (int j = i + 1; j < endpoints.size(); j++) {
                Location b = endpoints.get(j);
                if (components.get(a).equals(components.get(b))) continue;
                double distance = calc.realDistance(a, b);
                if (distance <= MAX_GAP_METERS && clearOfBuildings.test(a, b)) {
                    addEdge(a, b, distance, Edge.Kind.ESTIMATED_GAP);
                    count++;
                }
            }
        }
        return count;
    }

    public void connectPOIsToPaths(Calculator calc) {
        connectPOIsToPaths(calc, null);
    }

    public void connectPOIsToPaths(Calculator calc, Set<Long> surfaceNodes) {
        List<Location> roadNodes = new ArrayList<>();
        List<Location> pois = new ArrayList<>();
        for (Location loc : locations.values()) {
            boolean mapped = false;
            for (Edge edge : edges.get(loc)) {
                if (edge.getKind() == Edge.Kind.MAPPED) mapped = true;
            }
            if (mapped) roadNodes.add(loc);
            else if (loc.getType() != LocationType.PATH_NODE && edges.get(loc).isEmpty()) pois.add(loc);
        }
        roadNodes.sort(Comparator.comparingLong(Location::getId));
        for (Location poi : pois) {
            Location closest = null;
            double minDistance = MAX_ACCESS_METERS;
            for (Location road : roadNodes) {
                // Library map markers are inside buildings, not on the upper-level
                // bridge between blocks. Estimate access from a ground-level path.
                if (poi.getType() == LocationType.LIBRARY && surfaceNodes != null
                        && !surfaceNodes.contains(road.getId())) continue;
                double distance = calc.realDistance(poi, road);
                if (distance < minDistance) {
                    minDistance = distance;
                    closest = road;
                }
            }
            if (closest != null) addEdge(poi, closest, minDistance, Edge.Kind.POI_ACCESS);
        }
    }

    private static class RouteNode {
        final long id;
        final int gaps;
        final double distance;

        RouteNode(long id, int gaps, double distance) {
            this.id = id;
            this.gaps = gaps;
            this.distance = distance;
        }
    }

    // Prefer routes with fewer unverified road gaps; among those, shortest distance wins.
    private static final Comparator<RouteNode> ROUTE_ORDER = Comparator
            .comparingInt((RouteNode node) -> node.gaps)
            .thenComparingDouble(node -> node.distance);

    public List<Location> findShortestPath(long startId, long targetId) {
        if (!locations.containsKey(targetId)) return new ArrayList<>();
        return findRoute(startId, targetId, null);
    }

    public List<Location> findPathtoNearestSearchedLocation(long startId, LocationType targetType) {
        return findRoute(startId, null, targetType);
    }

    private List<Location> findRoute(long startId, Long targetId, LocationType targetType) {
        List<Location> path = new ArrayList<>();
        if (!locations.containsKey(startId)) return path;
        Map<Long, RouteNode> best = new HashMap<>();
        Map<Long, Long> previous = new HashMap<>();
        PriorityQueue<RouteNode> queue = new PriorityQueue<>(ROUTE_ORDER);
        RouteNode first = new RouteNode(startId, 0, 0);
        best.put(startId, first);
        queue.add(first);
        while (!queue.isEmpty()) {
            RouteNode current = queue.poll();
            if (best.get(current.id) != current) continue;
            Location loc = locations.get(current.id);
            if ((targetId != null && current.id == targetId)
                    || (targetType != null && current.id != startId && loc.getType() == targetType)) {
                Long id = current.id;
                while (id != null) {
                    path.add(locations.get(id));
                    id = previous.get(id);
                }
                Collections.reverse(path);
                return path;
            }
            for (Edge edge : edges.get(loc)) {
                long nextId = edge.getTo().getId();
                int gaps = current.gaps + (edge.getKind() == Edge.Kind.ESTIMATED_GAP ? 1 : 0);
                RouteNode candidate = new RouteNode(nextId, gaps, current.distance + edge.getDistance());
                if (!best.containsKey(nextId) || ROUTE_ORDER.compare(candidate, best.get(nextId)) < 0) {
                    best.put(nextId, candidate);
                    previous.put(nextId, current.id);
                    queue.add(candidate);
                }
            }
        }
        return path;
    }
}
