import java.util.List;
import java.util.Set;
import map.*;

/** Run with the project classes and org.json on the classpath, from the project root. */
public class CampusGraphRouteTest {
    private static final Calculator CALC = new Calculator();
    private static int checks;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }

    private static Location node(CampusGraph graph, long id, double meters, LocationType type) {
        Location loc = new Location(id, meters / 111195.0, 0, "Node " + id, type);
        graph.addLocation(loc);
        return loc;
    }

    private static void link(CampusGraph graph, Location a, Location b) {
        graph.addEdge(a, b, CALC.realDistance(a, b));
    }

    public static void main(String[] args) {
        CampusGraph graph = new CampusGraph();
        Location a = node(graph, 1, 0, LocationType.PATH_NODE);
        Location b = node(graph, 2, 20, LocationType.PATH_NODE);
        Location c = node(graph, 3, 29, LocationType.PATH_NODE);
        Location d = node(graph, 4, 55, LocationType.LIBRARY);
        Location e = node(graph, 5, 90, LocationType.PATH_NODE);
        Location f = node(graph, 6, 115, LocationType.PATH_NODE);
        link(graph, a, b);
        link(graph, c, d);
        link(graph, e, f);
        check(graph.findShortestPath(1, 4).isEmpty(), "Before repairing gap");
        Set<Long> surface = Set.of(1L, 2L, 3L, 4L, 5L, 6L);
        check(graph.connectShortGaps(CALC, surface, (x, y) -> true) == 1, "Only short gap added");
        List<Location> route = graph.findShortestPath(1, 4);
        check(route.equals(List.of(a, b, c, d)), "Reconstructed route");
        check(graph.countSegments(route, Edge.Kind.ESTIMATED_GAP) == 1, "Gap marked");
        check(graph.findShortestPath(1, 6).isEmpty(), "Long gap not fabricated");
        check(graph.findShortestPath(1, 999).isEmpty(), "Invalid endpoint rejected");
        check(graph.findPathtoNearestSearchedLocation(1, LocationType.LIBRARY).equals(route), "Nearest uses gap fallback");
        Location poi = node(graph, 7, 3, LocationType.OTHER);
        graph.connectPOIsToPaths(CALC);
        check(graph.getEdge(poi, a).getKind() == Edge.Kind.POI_ACCESS, "Approximate POI access marked");

        CampusGraph blocked = new CampusGraph();
        Location x = node(blocked, 1, 0, LocationType.PATH_NODE);
        Location y = node(blocked, 2, 20, LocationType.PATH_NODE);
        Location z = node(blocked, 3, 29, LocationType.PATH_NODE);
        Location w = node(blocked, 4, 55, LocationType.PATH_NODE);
        link(blocked, x, y); link(blocked, z, w);
        check(blocked.connectShortGaps(CALC, surface, (u, v) -> false) == 0, "Blocked gap rejected");
        check(blocked.connectShortGaps(CALC, Set.of(1L, 2L, 4L), (u, v) -> true) == 0, "Non-surface gap rejected");
        // Add a long mapped detour after creating an estimated shortcut: prefer mapped route.
        blocked.connectShortGaps(CALC, surface, (u, v) -> true);
        Location detour = node(blocked, 8, 300, LocationType.PATH_NODE);
        link(blocked, x, detour); link(blocked, detour, w);
        check(blocked.findShortestPath(1, 4).equals(List.of(x, detour, w)), "Mapped route preferred over shorter guessed link");

        CampusGraph campus = new MapDataLoader().loadBilkentMap();
        check(!campus.getLocations().isEmpty(), "Bundled campus loaded");
        Location mosque = campus.getLocation(194727475L);
        check(mosque != null && "Mescit".equals(mosque.getName()), "Mescit exists");
        for (long id : new long[]{12012767431L, 12012793475L}) {
            List<Location> campusRoute = campus.findShortestPath(id, mosque.getId());
            check(campusRoute.size() > 2, "Bilkent entrance to Mescit: " + id);
            check(campusRoute.get(0).getId() == id && campusRoute.get(campusRoute.size()-1) == mosque, "Correct endpoints");
            check(campus.countSegments(campusRoute, Edge.Kind.ESTIMATED_GAP) > 0, "Route uncertainty visible");
            double distance = 0;
            for (int i = 1; i < campusRoute.size(); i++) {
                Edge edge = campus.getEdge(campusRoute.get(i-1), campusRoute.get(i));
                if (edge == null) throw new AssertionError("Missing route edge");
                if (edge.getKind() == Edge.Kind.ESTIMATED_GAP && edge.getDistance() > 15.00001) throw new AssertionError("Gap too long");
                distance += edge.getDistance();
            }
            System.out.printf("Entrance %d -> Mescit: %.0f m; %d unverified road gaps; %d access links%n", id, distance,
                    campus.countSegments(campusRoute, Edge.Kind.ESTIMATED_GAP), campus.countSegments(campusRoute, Edge.Kind.POI_ACCESS));
        }
        for (long start : new long[]{12012767431L, 12012793475L, 194727475L}) {
            List<Location> nearest = campus.findPathtoNearestSearchedLocation(start, LocationType.LIBRARY);
            check(!nearest.isEmpty(), "Nearest library reachable from " + start);
            long libraryId = nearest.get(nearest.size() - 1).getId();
            check(libraryId == 2726309341L || libraryId == 2726309343L,
                    "Nearest library is Bilkent main campus");
            for (long target : new long[]{2726309341L, 2726309343L}) {
                List<Location> libraryRoute = campus.findShortestPath(start, target);
                check(!libraryRoute.isEmpty(), "Library block reachable: " + target);
                check(campus.getEdge(libraryRoute.get(libraryRoute.size()-2),
                        libraryRoute.get(libraryRoute.size()-1)).getKind() == Edge.Kind.POI_ACCESS,
                        "Library access marked estimated");
            }
        }
        System.out.println("Passed " + checks + " route checks.");
    }
}
