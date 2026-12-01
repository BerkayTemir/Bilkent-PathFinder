package map;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

public class CampusMapPane extends Pane {

    private final Canvas canvas;
    private CampusGraph graph;
    private List<Location> activeRoute = Collections.emptyList();
    private Location hoveredLocation = null;
    private Consumer<Location> onLocationSelected;

    // Web Mercator viewport state (centered on Bilkent Main Campus)
    private double centerLon = 32.7485;
    private double centerLat = 39.8695;
    private double zoom = 16.0;

    private double dragStartX;
    private double dragStartY;
    private boolean dragged;

    private final Map<String, Image> tileCache = new ConcurrentHashMap<>();
    private final Set<String> loadingTiles = ConcurrentHashMap.newKeySet();
    private final HttpClient httpClient = HttpClient.newHttpClient();

    public CampusMapPane() {
        canvas = new Canvas();
        getChildren().add(canvas);

        canvas.widthProperty().bind(widthProperty());
        canvas.heightProperty().bind(heightProperty());

        widthProperty().addListener((obs, o, n) -> redraw());
        heightProperty().addListener((obs, o, n) -> redraw());

        setupInteractions();
    }

    public void setGraph(CampusGraph graph) {
        this.graph = graph;
        redraw();
    }

    public void setActiveRoute(List<Location> route) {
        this.activeRoute = (route == null) ? Collections.emptyList() : new ArrayList<>(route);
        if (!this.activeRoute.isEmpty()) {
            centerOnRoute();
        }
        redraw();
    }

    public void setOnLocationSelected(Consumer<Location> listener) {
        this.onLocationSelected = listener;
    }

    public void zoomIn() {
        zoom = Math.min(18.5, zoom + 0.5);
        redraw();
    }

    public void zoomOut() {
        zoom = Math.max(14.0, zoom - 0.5);
        redraw();
    }

    public void resetView() {
        centerLon = 32.7485;
        centerLat = 39.8695;
        zoom = 16.0;
        redraw();
    }

    private void centerOnRoute() {
        double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
        double minLon = Double.MAX_VALUE, maxLon = -Double.MAX_VALUE;
        for (Location loc : activeRoute) {
            minLat = Math.min(minLat, loc.getLat());
            maxLat = Math.max(maxLat, loc.getLat());
            minLon = Math.min(minLon, loc.getLon());
            maxLon = Math.max(maxLon, loc.getLon());
        }
        centerLat = (minLat + maxLat) / 2.0;
        centerLon = (minLon + maxLon) / 2.0;
    }

    private void setupInteractions() {
        addEventHandler(ScrollEvent.SCROLL, event -> {
            double delta = event.getDeltaY() > 0 ? 0.4 : -0.4;
            zoom = Math.max(14.0, Math.min(18.5, zoom + delta));
            redraw();
            event.consume();
        });

        addEventHandler(MouseEvent.MOUSE_PRESSED, event -> {
            dragStartX = event.getX();
            dragStartY = event.getY();
            dragged = false;
        });

        addEventHandler(MouseEvent.MOUSE_DRAGGED, event -> {
            double dx = event.getX() - dragStartX;
            double dy = event.getY() - dragStartY;
            if (Math.hypot(dx, dy) > 3) {
                dragged = true;
            }
            dragStartX = event.getX();
            dragStartY = event.getY();

            double scale = Math.pow(2, zoom) * 256.0;
            double worldCenterX = lonToNormX(centerLon) * scale - dx;
            double worldCenterY = latToNormY(centerLat) * scale - dy;

            centerLon = normXToLon(worldCenterX / scale);
            centerLat = normYToLat(worldCenterY / scale);
            redraw();
        });

        addEventHandler(MouseEvent.MOUSE_MOVED, event -> {
            Location nearest = findPOIAt(event.getX(), event.getY(), 11.0);
            if (nearest != hoveredLocation) {
                hoveredLocation = nearest;
                redraw();
            }
        });

        addEventHandler(MouseEvent.MOUSE_CLICKED, event -> {
            if (!dragged) {
                Location clicked = findPOIAt(event.getX(), event.getY(), 12.0);
                if (clicked != null && onLocationSelected != null) {
                    onLocationSelected.accept(clicked);
                }
            }
        });
    }

    private Location findPOIAt(double screenX, double screenY, double radius) {
        if (graph == null) {
            return null;
        }
        Location best = null;
        double bestDist = radius;
        for (Location loc : graph.getLocations().values()) {
            if (loc.getType() == LocationType.PATH_NODE || loc.getName().equals("No Name")) {
                continue;
            }
            Point2D pt = toScreen(loc.getLon(), loc.getLat());
            double d = pt.distance(screenX, screenY);
            if (d < bestDist) {
                bestDist = d;
                best = loc;
            }
        }
        return best;
    }

    public void redraw() {
        double w = canvas.getWidth();
        double h = canvas.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }

        GraphicsContext gc = canvas.getGraphicsContext2D();
        gc.clearRect(0, 0, w, h);
        gc.setFill(Color.web("#EFF6FF"));
        gc.fillRect(0, 0, w, h);

        drawTiles(gc, w, h);

        if (graph == null) {
            gc.setFill(Color.web("#1E3A8A"));
            gc.setFont(Font.font("System", FontWeight.BOLD, 14));
            gc.fillText("Harita verileri yükleniyor...", 24, 36);
            return;
        }

        // 1. Vektör yol ağı (yakınlaştırınca belirginleşir)
        if (zoom >= 15.5) {
            gc.setStroke(Color.rgb(30, 58, 138, 0.18));
            gc.setLineWidth(1.2);
            for (List<Edge> edgeList : graph.getEdges().values()) {
                for (Edge edge : edgeList) {
                    Point2D p1 = toScreen(edge.getFrom().getLon(), edge.getFrom().getLat());
                    Point2D p2 = toScreen(edge.getTo().getLon(), edge.getTo().getLat());
                    if ((p1.getX() < -50 && p2.getX() < -50) || (p1.getX() > w + 50 && p2.getX() > w + 50)) {
                        continue;
                    }
                    gc.strokeLine(p1.getX(), p1.getY(), p2.getX(), p2.getY());
                }
            }
        }

        // 2. POI Noktaları (Kafe, Akademik Bina, Yurt, Durak, SİA)
        for (Location loc : graph.getLocations().values()) {
            if (loc.getType() == LocationType.PATH_NODE || loc.getName().equals("No Name")) {
                continue;
            }
            Point2D p = toScreen(loc.getLon(), loc.getLat());
            if (p.getX() < -20 || p.getX() > w + 20 || p.getY() < -20 || p.getY() > h + 20) {
                continue;
            }

            Color c = getColorForType(loc.getType());
            double r = (loc == hoveredLocation) ? 7.5 : 4.8;

            gc.setFill(Color.WHITE);
            gc.fillOval(p.getX() - r - 1.5, p.getY() - r - 1.5, (r + 1.5) * 2, (r + 1.5) * 2);
            gc.setFill(c);
            gc.fillOval(p.getX() - r, p.getY() - r, r * 2, r * 2);
        }

        // 3. Aktif Dijkstra Rotası
        if (activeRoute.size() >= 2) {
            gc.setLineCap(StrokeLineCap.ROUND);
            gc.setLineJoin(StrokeLineJoin.ROUND);

            // Dış parlama çizgisi
            gc.setStroke(Color.rgb(59, 111, 196, 0.35));
            gc.setLineWidth(9.0);
            strokeRoute(gc);

            // Ana rota çizgisi
            gc.setStroke(Color.web("#1E3A8A"));
            gc.setLineWidth(4.5);
            strokeRoute(gc);

            // Başlangıç ve Bitiş Pinleri
            Point2D startPt = toScreen(activeRoute.get(0).getLon(), activeRoute.get(0).getLat());
            Point2D endPt = toScreen(activeRoute.get(activeRoute.size() - 1).getLon(), activeRoute.get(activeRoute.size() - 1).getLat());

            drawPin(gc, startPt, Color.web("#10B981"), "Başlangıç");
            drawPin(gc, endPt, Color.web("#EF4444"), activeRoute.get(activeRoute.size() - 1).getName());
        }

        // 4. Hover Etiketi (Tooltip)
        if (hoveredLocation != null) {
            Point2D p = toScreen(hoveredLocation.getLon(), hoveredLocation.getLat());
            String label = hoveredLocation.getName() + " (" + hoveredLocation.getType() + ")";
            double boxW = label.length() * 6.8 + 18;
            double boxX = Math.min(w - boxW - 10, p.getX() + 10);
            double boxY = Math.max(10, p.getY() - 28);

            gc.setFill(Color.web("#172B4D"));
            gc.fillRoundRect(boxX, boxY, boxW, 24, 8, 8);
            gc.setFill(Color.WHITE);
            gc.setFont(Font.font("System", FontWeight.SEMI_BOLD, 12));
            gc.fillText(label, boxX + 9, boxY + 16);
        }
    }

    private void strokeRoute(GraphicsContext gc) {
        for (int i = 0; i < activeRoute.size() - 1; i++) {
            Point2D p1 = toScreen(activeRoute.get(i).getLon(), activeRoute.get(i).getLat());
            Point2D p2 = toScreen(activeRoute.get(i + 1).getLon(), activeRoute.get(i + 1).getLat());
            gc.strokeLine(p1.getX(), p1.getY(), p2.getX(), p2.getY());
        }
    }

    private void drawPin(GraphicsContext gc, Point2D pt, Color color, String text) {
        gc.setFill(Color.WHITE);
        gc.fillOval(pt.getX() - 9, pt.getY() - 9, 18, 18);
        gc.setFill(color);
        gc.fillOval(pt.getX() - 6.5, pt.getY() - 6.5, 13, 13);

        gc.setFill(Color.web("#172B4D"));
        gc.setFont(Font.font("System", FontWeight.BOLD, 12));
        gc.fillText(text, pt.getX() + 11, pt.getY() + 4);
    }

    private void drawTiles(GraphicsContext gc, double w, double h) {
        int tileZoom = (int) Math.round(zoom);
        tileZoom = Math.max(14, Math.min(18, tileZoom));

        double totalScale = Math.pow(2, zoom) * 256.0;
        double tileScale = Math.pow(2, zoom - tileZoom) * 256.0;

        double centerWorldX = lonToNormX(centerLon) * totalScale;
        double centerWorldY = latToNormY(centerLat) * totalScale;

        double topLeftX = centerWorldX - w / 2.0;
        double topLeftY = centerWorldY - h / 2.0;

        int minTileX = (int) Math.floor(topLeftX / tileScale);
        int maxTileX = (int) Math.floor((topLeftX + w) / tileScale);
        int minTileY = (int) Math.floor(topLeftY / tileScale);
        int maxTileY = (int) Math.floor((topLeftY + h) / tileScale);

        int maxIndex = (1 << tileZoom) - 1;

        for (int tx = minTileX; tx <= maxTileX; tx++) {
            for (int ty = minTileY; ty <= maxTileY; ty++) {
                if (tx < 0 || ty < 0 || tx > maxIndex || ty > maxIndex) {
                    continue;
                }
                Image img = getTile(tileZoom, tx, ty);
                double drawX = tx * tileScale - topLeftX;
                double drawY = ty * tileScale - topLeftY;
                if (img != null && !img.isError()) {
                    gc.drawImage(img, drawX, drawY, tileScale + 0.5, tileScale + 0.5);
                }
            }
        }
    }

    private Image getTile(int z, int x, int y) {
        String key = z + "/" + x + "/" + y;
        Image cached = tileCache.get(key);
        if (cached != null) {
            return cached;
        }

        Path localPath = Paths.get("map_tiles", String.valueOf(z), String.valueOf(x), y + ".png");
        if (Files.exists(localPath)) {
            Image img = new Image(localPath.toUri().toString());
            tileCache.put(key, img);
            return img;
        }

        if (loadingTiles.add(key)) {
            CompletableFuture.runAsync(() -> {
                try {
                    String url = "https://tile.openstreetmap.org/" + z + "/" + x + "/" + y + ".png";
                    HttpRequest req = HttpRequest.newBuilder()
                            .uri(URI.create(url))
                            .header("User-Agent", "BilkentPathFinderApp/1.0 (Student CS102 Project)")
                            .GET()
                            .build();
                    HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
                    if (resp.statusCode() == 200) {
                        Files.createDirectories(localPath.getParent());
                        Files.write(localPath, resp.body());
                        Image loaded = new Image(localPath.toUri().toString());
                        tileCache.put(key, loaded);
                        Platform.runLater(this::redraw);
                    }
                } catch (Exception ignored) {
                } finally {
                    loadingTiles.remove(key);
                }
            });
        }
        return null;
    }

    private Point2D toScreen(double lon, double lat) {
        double scale = Math.pow(2, zoom) * 256.0;
        double x = (lonToNormX(lon) - lonToNormX(centerLon)) * scale + canvas.getWidth() / 2.0;
        double y = (latToNormY(lat) - latToNormY(centerLat)) * scale + canvas.getHeight() / 2.0;
        return new Point2D(x, y);
    }

    private double lonToNormX(double lon) {
        return (lon + 180.0) / 360.0;
    }

    private double latToNormY(double lat) {
        double rad = Math.toRadians(lat);
        return (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0;
    }

    private double normXToLon(double x) {
        return x * 360.0 - 180.0;
    }

    private double normYToLat(double y) {
        double n = Math.PI - 2.0 * Math.PI * y;
        return Math.toDegrees(Math.atan(0.5 * (Math.exp(n) - Math.exp(-n))));
    }

    private Color getColorForType(LocationType type) {
        return switch (type) {
            case CAFE_DINING -> Color.web("#F59E0B");       // Turuncu
            case ACADEMIC_BUILDING -> Color.web("#2563EB"); // Mavi
            case DORM -> Color.web("#10B981");              // Yeşil
            case LIBRARY -> Color.web("#8B5CF6");           // Mor
            case RING_STOP -> Color.web("#06B6D4");         // Turkuaz
            case SMOKING_AREA -> Color.web("#EF4444");      // Kırmızı
            default -> Color.web("#64748B");
        };
    }
}