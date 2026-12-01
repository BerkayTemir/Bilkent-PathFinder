package map;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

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
        if (from == null || to == null || !edges.containsKey(from) || !edges.containsKey(to)) {
            return;
        }

        edges.get(from).add(new Edge(from, to, distance));
        edges.get(to).add(new Edge(to, from, distance));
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

    private static class RouteNode {
        long id;
        double distance;

        public RouteNode(long id, double distance) {
            this.id = id;
            this.distance = distance;
        }
    }

    public void connectPOIsToPaths(Calculator calc) {
        List<Location> activeRoadNodes = new ArrayList<>();
        List<Location> pois = new ArrayList<>();

        for (Location loc : locations.values()) {
            List<Edge> nodeEdges = edges.get(loc);
            if (loc.getType() == LocationType.PATH_NODE && nodeEdges != null && !nodeEdges.isEmpty()) {
                activeRoadNodes.add(loc);
            } else if (loc.getType() != LocationType.PATH_NODE) {
                pois.add(loc);
            }
        }

        for (Location poi : pois) {
            Location closestPath = null;
            double minDistance = Double.MAX_VALUE;

            for (Location roadNode : activeRoadNodes) {
                double currDistance = calc.realDistance(poi, roadNode);
                if (currDistance < minDistance) {
                    minDistance = currDistance;
                    closestPath = roadNode;
                }
            }

            if (closestPath != null) {
                addEdge(poi, closestPath, minDistance);
            }
        }

        System.out.println("All POIs are connected with active roads (" + activeRoadNodes.size() + " road nodes).");
    }

    public List<Location> findShortestPath(long startId, long targetId) {
        Map<Long, Double> distances = new HashMap<>();
        Map<Long, Long> previous = new HashMap<>();

        PriorityQueue<RouteNode> pq = new PriorityQueue<>(Comparator.comparingDouble(a -> a.distance));

        distances.put(startId, 0.0);
        pq.add(new RouteNode(startId, 0.0));

        while (!pq.isEmpty()) {
            RouteNode current = pq.poll();
            if (current.id == targetId) {
                break;
            }
            List<Edge> neighbours = getNeighbours(getLocation(current.id));
            if (neighbours == null) {
                continue;
            }
            for (Edge edge : neighbours) {
                long neighbourId = edge.getTo().getId();
                double newDistance = current.distance + edge.getDistance();

                if (newDistance < distances.getOrDefault(neighbourId, Double.MAX_VALUE)) {
                    distances.put(neighbourId, newDistance);
                    previous.put(neighbourId, current.id);
                    pq.add(new RouteNode(neighbourId, newDistance));
                }
            }
        }

        List<Location> path = new ArrayList<>();
        if (previous.get(targetId) == null && targetId != startId) {
            return path;
        }
        Long currId = targetId;

        while (currId != null && currId != startId) {
            path.add(getLocation(currId));
            currId = previous.get(currId);
        }
        if (getLocation(startId) != null) {
            path.add(getLocation(startId));
        }
        Collections.reverse(path);

        return path;
    }

    public List<Location> findPathtoNearestSearchedLocation(long startId, LocationType targetType) {
        Map<Long, Double> distances = new HashMap<>();
        Map<Long, Long> previous = new HashMap<>();

        PriorityQueue<RouteNode> pq = new PriorityQueue<>(Comparator.comparingDouble(a -> a.distance));

        distances.put(startId, 0.0);
        pq.add(new RouteNode(startId, 0.0));

        long targetId = -1;

        while (!pq.isEmpty()) {
            RouteNode current = pq.poll();
            Location currLoc = getLocation(current.id);
            if (currLoc != null && currLoc.getType() == targetType && current.id != startId) {
                targetId = current.id;
                break;
            }
            List<Edge> neighbours = getNeighbours(currLoc);
            if (neighbours == null) {
                continue;
            }
            for (Edge edge : neighbours) {
                long neighbourId = edge.getTo().getId();
                double newDistance = current.distance + edge.getDistance();

                if (newDistance < distances.getOrDefault(neighbourId, Double.MAX_VALUE)) {
                    distances.put(neighbourId, newDistance);
                    previous.put(neighbourId, current.id);
                    pq.add(new RouteNode(neighbourId, newDistance));
                }
            }
        }

        List<Location> path = new ArrayList<>();
        if (targetId == -1) {
            return path;
        }
        Long currId = targetId;

        while (currId != null && currId != startId) {
            path.add(getLocation(currId));
            currId = previous.get(currId);
        }
        if (getLocation(startId) != null) {
            path.add(getLocation(startId));
        }
        Collections.reverse(path);

        return path;
    }
}