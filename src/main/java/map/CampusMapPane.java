package map;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;

public class CampusMapPane extends Pane {

    // Bilkent Campus Boundaries (matches MapDataLoader)
    private static final double MIN_LAT = 39.8600;
    private static final double MAX_LAT = 39.8820;
    private static final double MIN_LON = 32.7320;
    private static final double MAX_LON = 32.7620;

    private static final double DEFAULT_CENTER_LAT = 39.8685;
    private static final double DEFAULT_CENTER_LON = 32.7485;
    private static final int DEFAULT_ZOOM = 16;
    private static final int MIN_ZOOM = 15;
    private static final int MAX_ZOOM = 19;
    private static final int TILE_SIZE = 256;

    private final Canvas canvas = new Canvas();
    private final Calculator calculator = new Calculator();
    private final Map<String, Image> tileCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> pendingTiles = new ConcurrentHashMap<>();
    private final ExecutorService tileExecutor = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "osm-tile-loader");
        t.setDaemon(true);
        return t;
    });
    private final HttpClient httpClient = HttpClient.newHttpClient();

    private CampusGraph graph;
    private List<Location> activeRoute = new ArrayList<>();
    private Location startLocation;
    private Location targetLocation;
    private Location selectedLocation;
    private Consumer<Location> onLocationSelected;
    private Consumer<Location> onStartLocationSelected;

    public void setOnStartLocationSelected(Consumer<Location> listener) {
        this.onStartLocationSelected = listener;
    }

    private double centerLat = DEFAULT_CENTER_LAT;
    private double centerLon = DEFAULT_CENTER_LON;
    private int zoom = DEFAULT_ZOOM;

    private double dragStartX;
    private double dragStartY;
    private boolean dragged;

    public CampusMapPane() {
        getChildren().add(canvas);
        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());

        widthProperty().addListener((obs, o, n) -> draw());
        heightProperty().addListener((obs, o, n) -> draw());

        setupInteractions();
    }

    public void setGraph(CampusGraph graph) {
        this.graph = graph;
        draw();
    }

    public void setSelectedEndpoints(Location start, Location target) {
        this.startLocation = start;
        this.targetLocation = target;
        draw();
    }

    public void setActiveRoute(List<Location> route) {
        this.activeRoute = (route != null) ? new ArrayList<>(route) : new ArrayList<>();
        if (!this.activeRoute.isEmpty()) {
            this.startLocation = this.activeRoute.get(0);
            this.targetLocation = this.activeRoute.get(this.activeRoute.size() - 1);
            Location mid = this.activeRoute.get(this.activeRoute.size() / 2);
            centerLat = clamp(mid.getLat(), MIN_LAT, MAX_LAT);
            centerLon = clamp(mid.getLon(), MIN_LON, MAX_LON);
        }
        draw();
    }

    public void setOnLocationSelected(Consumer<Location> listener) {
        this.onLocationSelected = listener;
    }

    public void zoomIn() {
        if (zoom < MAX_ZOOM) {
            zoom++;
            draw();
        }
    }

    public void zoomOut() {
        if (zoom > MIN_ZOOM) {
            zoom--;
            draw();
        }
    }

    public void resetView() {
        centerLat = DEFAULT_CENTER_LAT;
        centerLon = DEFAULT_CENTER_LON;
        zoom = DEFAULT_ZOOM;
        draw();
    }

    private void setupInteractions() {
        setOnMousePressed(e -> {
            dragStartX = e.getX();
            dragStartY = e.getY();
            dragged = false;
        });

        setOnMouseDragged(e -> {
            double dx = e.getX() - dragStartX;
            double dy = e.getY() - dragStartY;
            if (Math.hypot(dx, dy) > 3) {
                dragged = true;
            }
            dragStartX = e.getX();
            dragStartY = e.getY();

            double scale = TILE_SIZE * Math.pow(2, zoom);
            double lonDelta = (dx / scale) * 360.0;
            double latRad = Math.toRadians(centerLat);
            double latDelta = (dy / scale) * 360.0 * Math.cos(latRad);

            centerLon = clamp(centerLon - lonDelta, MIN_LON, MAX_LON);
            centerLat = clamp(centerLat + latDelta, MIN_LAT, MAX_LAT);
            draw();
        });

        setOnMouseClicked(e -> {
            if (dragged || graph == null) {
                return;
            }
            if (e.getButton() == javafx.scene.input.MouseButton.SECONDARY) {
                Location clickedStart = findNearestPoiAt(e.getX(), e.getY(), 45.0);
                if (clickedStart != null) {
                    startLocation = clickedStart;
                    draw();
                    if (onStartLocationSelected != null) {
                        onStartLocationSelected.accept(clickedStart);
                    }
                }
                return;
            }

            Location clicked = findNearestPoiAt(e.getX(), e.getY(), 16.0);
            if (clicked != null) {
                selectedLocation = clicked;
                draw();
                if (onLocationSelected != null) {
                    onLocationSelected.accept(clicked);
                }
            }
        });

        setOnScroll(e -> {
            if (e.getDeltaY() > 0) {
                zoomIn();
            } else if (e.getDeltaY() < 0) {
                zoomOut();
            }
        });
    }

    private Location findNearestPoiAt(double mouseX, double mouseY, double maxPixelRadius) {
        Location best = null;
        double bestDist = maxPixelRadius;

        for (Location loc : graph.getNamedPOIs()) {
            double[] px = latLonToScreen(loc.getLat(), loc.getLon());
            double d = Math.hypot(px[0] - mouseX, px[1] - mouseY);
            if (d < bestDist) {
                bestDist = d;
                best = loc;
            }
        }
        return best;
    }

    private void draw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.setFill(Color.web("#E2E8F0"));
        gc.fillRect(0, 0, w, h);

        drawBaseTiles(gc, w, h);
        drawCampusBoundary(gc, w, h);
        drawWalkablePaths(gc);
        drawActiveRoute(gc);
        drawPOIs(gc);
    }

    private void drawBaseTiles(GraphicsContext gc, double w, double h) {
        double centerWorldX = lonToWorldX(centerLon, zoom);
        double centerWorldY = latToWorldY(centerLat, zoom);

        double topLeftWorldX = centerWorldX - (w / 2.0) / TILE_SIZE;
        double topLeftWorldY = centerWorldY - (h / 2.0) / TILE_SIZE;

        int minTileX = (int) Math.floor(topLeftWorldX);
        int minTileY = (int) Math.floor(topLeftWorldY);
        int maxTileX = (int) Math.floor(topLeftWorldX + w / TILE_SIZE);
        int maxTileY = (int) Math.floor(topLeftWorldY + h / TILE_SIZE);
        int numTiles = 1 << zoom;

        for (int tx = minTileX; tx <= maxTileX; tx++) {
            for (int ty = minTileY; ty <= maxTileY; ty++) {
                if (ty < 0 || ty >= numTiles) {
                    continue;
                }
                int wrappedX = ((tx % numTiles) + numTiles) % numTiles;
                double screenX = (tx - topLeftWorldX) * TILE_SIZE;
                double screenY = (ty - topLeftWorldY) * TILE_SIZE;

                Image tile = getTileImage(zoom, wrappedX, ty);
                if (tile != null) {
                    gc.drawImage(tile, screenX, screenY, TILE_SIZE, TILE_SIZE);
                }
            }
        }
    }

    private void drawCampusBoundary(GraphicsContext gc, double w, double h) {
        double[] topLeft = latLonToScreen(MAX_LAT, MIN_LON);
        double[] bottomRight = latLonToScreen(MIN_LAT, MAX_LON);

        double boxX = topLeft[0];
        double boxY = topLeft[1];
        double boxW = bottomRight[0] - topLeft[0];
        double boxH = bottomRight[1] - topLeft[1];

        gc.setFill(Color.rgb(15, 23, 42, 0.14));
        if (boxY > 0) {
            gc.fillRect(0, 0, w, Math.min(h, boxY));
        }
        if (boxY + boxH < h) {
            double startY = Math.max(0, boxY + boxH);
            gc.fillRect(0, startY, w, h - startY);
        }
        double midTop = Math.max(0, boxY);
        double midBottom = Math.min(h, boxY + boxH);
        if (midBottom > midTop) {
            if (boxX > 0) {
                gc.fillRect(0, midTop, Math.min(w, boxX), midBottom - midTop);
            }
            if (boxX + boxW < w) {
                double startX = Math.max(0, boxX + boxW);
                gc.fillRect(startX, midTop, w - startX, midBottom - midTop);
            }
        }

        gc.save();
        gc.setStroke(Color.web("#1E3A8A", 0.75));
        gc.setLineWidth(2.2);
        gc.setLineDashes(10, 6);
        gc.strokeRect(boxX, boxY, boxW, boxH);
        gc.restore();

        gc.setFill(Color.web("#1E3A8A"));
        gc.setFont(Font.font("System", FontWeight.BOLD, 12));
        gc.fillText("Bilkent University Campus Boundary", boxX + 8, boxY - 6);
    }

    private void drawWalkablePaths(GraphicsContext gc) {
        if (graph == null) {
            return;
        }
        gc.setStroke(Color.web("#64748B", 0.25));
        gc.setLineWidth(1.2);

        for (Map.Entry<Location, List<Edge>> entry : graph.getEdges().entrySet()) {
            Location from = entry.getKey();
            if (from.getType() != LocationType.PATH_NODE) {
                continue;
            }
            double[] p1 = latLonToScreen(from.getLat(), from.getLon());
            for (Edge edge : entry.getValue()) {
                Location to = edge.getTo();
                if (edge.getKind() != Edge.Kind.MAPPED || to.getType() != LocationType.PATH_NODE || from.getId() > to.getId()) {
                    continue;
                }
                double[] p2 = latLonToScreen(to.getLat(), to.getLon());
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            }
        }
    }

    private void drawActiveRoute(GraphicsContext gc) {
        if (activeRoute != null && activeRoute.size() >= 2) {
            gc.setStroke(Color.web("#1E3A8A"));
            gc.setLineWidth(4.5);

            double totalMeters = 0;
            for (int i = 0; i < activeRoute.size() - 1; i++) {
                Location a = activeRoute.get(i);
                Location b = activeRoute.get(i + 1);
                totalMeters += calculator.realDistance(a, b);
                double[] p1 = latLonToScreen(a.getLat(), a.getLon());
                double[] p2 = latLonToScreen(b.getLat(), b.getLon());
                Edge edge = graph == null ? null : graph.getEdge(a, b);
                gc.save();
                if (edge == null || edge.getKind() != Edge.Kind.MAPPED) {
                    gc.setStroke(Color.web("#B45309"));
                    gc.setLineDashes(7, 5);
                }
                gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
                gc.restore();
            }

            Location start = activeRoute.get(0);
            Location end = activeRoute.get(activeRoute.size() - 1);
            drawPin(gc, start, Color.web("#16A34A"), "START");
            drawPin(gc, end, Color.web("#DC2626"), "TARGET");

            // Draw distance badge at the midpoint of the route
            Location midLoc = activeRoute.get(activeRoute.size() / 2);
            double[] midPx = latLonToScreen(midLoc.getLat(), midLoc.getLon());
            int minutes = Math.max(1, (int) Math.round(totalMeters / 75.0));
            boolean hasGap = graph != null && graph.countSegments(activeRoute, Edge.Kind.ESTIMATED_GAP) > 0;
            boolean hasAccess = graph != null && graph.countSegments(activeRoute, Edge.Kind.POI_ACCESS) > 0;
            String distText = (hasGap ? "Unverified: ~" : hasAccess ? "~" : "")
                    + formatDistance(totalMeters) + " • ~" + minutes + " min";
            drawDistanceBadge(gc, midPx[0], midPx[1] - 18, distText);
            return;
        }

        // Fallback: if two endpoints are selected without a walking path, draw dashed direct line + distance
        if (startLocation != null && targetLocation != null && startLocation.getId() != targetLocation.getId()) {
            double[] p1 = latLonToScreen(startLocation.getLat(), startLocation.getLon());
            double[] p2 = latLonToScreen(targetLocation.getLat(), targetLocation.getLon());

            gc.save();
            gc.setStroke(Color.web("#DC2626", 0.75));
            gc.setLineWidth(2.5);
            gc.setLineDashes(8, 6);
            gc.strokeLine(p1[0], p1[1], p2[0], p2[1]);
            gc.restore();

            drawPin(gc, startLocation, Color.web("#16A34A"), "START");
            drawPin(gc, targetLocation, Color.web("#DC2626"), "TARGET");

            double directMeters = calculator.realDistance(startLocation, targetLocation);
            drawDistanceBadge(gc, (p1[0] + p2[0]) / 2.0, (p1[1] + p2[1]) / 2.0 - 16, "Direct: " + formatDistance(directMeters));
        } else if (startLocation != null) {
            drawPin(gc, startLocation, Color.web("#16A34A"), "START");
        }
    }

    private void drawDistanceBadge(GraphicsContext gc, double centerX, double centerY, String text) {
        Font font = Font.font("System", FontWeight.BOLD, 12);
        Text measure = new Text(text);
        measure.setFont(font);
        double textW = measure.getLayoutBounds().getWidth();
        double padX = 10;
        double boxW = textW + padX * 2;
        double boxH = 24;
        double x = centerX - boxW / 2.0;
        double y = centerY - boxH / 2.0;

        gc.setFill(Color.web("#1E3A8A"));
        gc.fillRoundRect(x, y, boxW, boxH, 12, 12);
        gc.setStroke(Color.WHITE);
        gc.setLineWidth(1.5);
        gc.strokeRoundRect(x, y, boxW, boxH, 12, 12);

        gc.setFill(Color.WHITE);
        gc.setFont(font);
        gc.fillText(text, x + padX, y + 16);
    }

    private String formatDistance(double meters) {
        if (meters >= 1000.0) {
            return String.format("%.2f km", meters / 1000.0);
        }
        return String.format("%.0f m", meters);
    }

    private void drawPOIs(GraphicsContext gc) {
        if (graph == null) {
            return;
        }
        gc.setFont(Font.font("System", FontWeight.BOLD, 10));

        for (Location loc : graph.getNamedPOIs()) {
            double[] px = latLonToScreen(loc.getLat(), loc.getLon());
            if (px[0] < -20 || px[0] > canvas.getWidth() + 20 || px[1] < -20 || px[1] > canvas.getHeight() + 20) {
                continue;
            }

            Color color = switch (loc.getType()) {
                case CAFE_DINING -> Color.web("#D97706");
                case DORM -> Color.web("#059669");
                case LIBRARY -> Color.web("#7C3AED");
                case RING_STOP -> Color.web("#2563EB");
                case SMOKING_AREA -> Color.web("#475569");
                default -> Color.web("#1E3A8A");
            };

            double r = (selectedLocation != null && selectedLocation.getId() == loc.getId()) ? 6.5 : 4.2;
            gc.setFill(color);
            gc.fillOval(px[0] - r, px[1] - r, r * 2, r * 2);
            gc.setStroke(Color.WHITE);
            gc.setLineWidth(1.2);
            gc.strokeOval(px[0] - r, px[1] - r, r * 2, r * 2);

            if (zoom >= 17) {
                gc.setFill(Color.web("#0F172A"));
                gc.fillText(loc.getName(), px[0] + 7, px[1] + 3);
            }
        }
    }

    private void drawPin(GraphicsContext gc, Location loc, Color color, String badge) {
        double[] px = latLonToScreen(loc.getLat(), loc.getLon());
        gc.setFill(color);
        gc.fillOval(px[0] - 8, px[1] - 8, 16, 16);
        gc.setStroke(Color.WHITE);
        gc.setLineWidth(2);
        gc.strokeOval(px[0] - 8, px[1] - 8, 16, 16);

        gc.setFont(Font.font("System", FontWeight.BOLD, 11));
        gc.fillText(badge + ": " + loc.getName(), px[0] + 11, px[1] + 4);
    }

    private Image getTileImage(int z, int x, int y) {
        String key = z + "/" + x + "/" + y;
        Image cached = tileCache.get(key);
        if (cached != null) {
            return cached;
        }
        if (pendingTiles.putIfAbsent(key, true) != null) {
            return null;
        }

        tileExecutor.submit(() -> {
            try {
                Path cacheFile = Paths.get("map_tiles", String.valueOf(z), String.valueOf(x), y + ".png");
                byte[] bytes;
                if (Files.exists(cacheFile)) {
                    bytes = Files.readAllBytes(cacheFile);
                } else {
                    String url = "https://tile.openstreetmap.org/" + z + "/" + x + "/" + y + ".png";
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(url))
                            .header("User-Agent", "BilkentPathFinderApp/1.0 (Student CS102 Project)")
                            .GET()
                            .build();
                    HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
                    if (resp.statusCode() != 200) {
                        return;
                    }
                    bytes = resp.body();
                    Files.createDirectories(cacheFile.getParent());
                    Files.write(cacheFile, bytes);
                }

                Image fxImage = new Image(new ByteArrayInputStream(bytes));
                if (!fxImage.isError()) {
                    tileCache.put(key, fxImage);
                    Platform.runLater(this::draw);
                }
            } catch (Exception ignored) {
            } finally {
                pendingTiles.remove(key);
            }
        });
        return null;
    }

    private double[] latLonToScreen(double lat, double lon) {
        double centerWorldX = lonToWorldX(centerLon, zoom);
        double centerWorldY = latToWorldY(centerLat, zoom);
        double targetWorldX = lonToWorldX(lon, zoom);
        double targetWorldY = latToWorldY(lat, zoom);

        double x = (canvas.getWidth() / 2.0) + (targetWorldX - centerWorldX) * TILE_SIZE;
        double y = (canvas.getHeight() / 2.0) + (targetWorldY - centerWorldY) * TILE_SIZE;
        return new double[]{x, y};
    }

    private double lonToWorldX(double lon, int z) {
        return ((lon + 180.0) / 360.0) * (1 << z);
    }

    private double latToWorldY(double lat, int z) {
        double rad = Math.toRadians(lat);
        return (1.0 - Math.log(Math.tan(rad) + (1.0 / Math.cos(rad))) / Math.PI) / 2.0 * (1 << z);
    }

    private double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }
}