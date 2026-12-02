package controller;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import map.Calculator;
import map.CampusGraph;
import map.CampusMapPane;
import map.Edge;
import map.Location;
import map.LocationType;
import map.MapDataLoader;
import model.Course;
import service.CourseService;
import service.FavoritePlaceService;
import service.FriendRequestService;
import service.ScheduleCalculator;
import service.ScheduleRouteService;

public class MainPageController extends PageController {

    @FXML private Button navigationButton;
    @FXML private Button favoritePlacesButton;
    @FXML private Button scheduleButton;
    @FXML private Button friendsButton;
    @FXML private Label friendRequestBadge;

    @FXML private StackPane mapContainer;
    @FXML private ComboBox<Location> startComboBox;
    @FXML private ComboBox<Location> targetComboBox;
    @FXML private Label routeSummaryLabel;
    @FXML private javafx.scene.control.Menu favoritesStartMenu;
    private final java.nio.file.Path myLocationPath = service.LocalUserStorage.file("my_location.txt");

    private CampusMapPane mapPane;
    private CampusGraph campusGraph;
    private final Calculator calculator = new Calculator();
    private final FavoritePlaceService favoriteService = new FavoritePlaceService();

    private VBox distanceInfoCard;
    private Label cardTitleLabel;
    private Label walkingDistanceValueLabel;
    private Label directDistanceValueLabel;
    private Label durationValueLabel;
    private Label stepsValueLabel;
    private boolean updatingSelection;

    private Timeline notificationTimer;
    private boolean loadingRequests;
    private int notificationGeneration;

    @FXML
    private void initialize() {
        setupMapComponent();
        setupSelectionListeners();
        loadMapDataAsync();

        friendsButton.sceneProperty().addListener((observable, oldScene, newScene) -> {
            if (notificationTimer != null) {
                notificationTimer.stop();
            }
            notificationGeneration++;
            loadingRequests = false;

            if (newScene != null) {
                refreshFriendRequestBadge();
                notificationTimer = new Timeline(new KeyFrame(Duration.seconds(5), e -> refreshFriendRequestBadge()));
                notificationTimer.setCycleCount(Timeline.INDEFINITE);
                notificationTimer.play();
            }
        });
    }

    private void setupSelectionListeners() {
        startComboBox.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingSelection) {
                onEndpointsChanged();
            }
        });
        targetComboBox.valueProperty().addListener((obs, oldVal, newVal) -> {
            if (!updatingSelection) {
                onEndpointsChanged();
            }
        });
    }

    private void onEndpointsChanged() {
        Location start = startComboBox.getValue();
        Location target = targetComboBox.getValue();
        mapPane.setSelectedEndpoints(start, target);

        if (start != null && target != null && start.getId() != target.getId()) {
            handleCalculateRoute();
        } else if (start != null && target != null) {
            distanceInfoCard.setVisible(false);
            mapPane.setActiveRoute(null);
            routeSummaryLabel.setText("Start and destination cannot be the same.");
        } else {
            distanceInfoCard.setVisible(false);
            mapPane.setActiveRoute(null);
        }
    }

    private void setupMapComponent() {
        mapPane = new CampusMapPane();

        mapPane.setOnLocationSelected(loc -> {
            targetComboBox.setValue(loc);
            if (startComboBox.getValue() == null) {
                routeSummaryLabel.setText("Selected destination: " + loc.getName());
            }
        });

        mapPane.setOnStartLocationSelected(loc -> {
            startComboBox.setValue(loc);
            routeSummaryLabel.setText("📍 Start: " + loc.getName());
        });

        cardTitleLabel = new Label("Route Distance");
        cardTitleLabel.setStyle("-fx-text-fill: #172B4D; -fx-font-size: 13px; -fx-font-weight: bold;");

        walkingDistanceValueLabel = new Label("-");
        walkingDistanceValueLabel.setStyle("-fx-text-fill: #1E3A8A; -fx-font-size: 15px; -fx-font-weight: bold;");

        directDistanceValueLabel = new Label("-");
        directDistanceValueLabel.setStyle("-fx-text-fill: #334155; -fx-font-size: 13px; -fx-font-weight: bold;");

        durationValueLabel = new Label("-");
        durationValueLabel.setStyle("-fx-text-fill: #059669; -fx-font-size: 13px; -fx-font-weight: bold;");

        stepsValueLabel = new Label("-");
        stepsValueLabel.setStyle("-fx-text-fill: #475569; -fx-font-size: 13px; -fx-font-weight: bold;");

        HBox metricsRow = new HBox(16,
                createMetricColumn("Est. walk", walkingDistanceValueLabel),
                createMetricColumn("Direct", directDistanceValueLabel),
                createMetricColumn("Est. Time", durationValueLabel),
                createMetricColumn("Est. Steps", stepsValueLabel)
        );

        distanceInfoCard = new VBox(6, cardTitleLabel, metricsRow);
        distanceInfoCard.setStyle("-fx-background-color: rgba(255,255,255,0.96); -fx-padding: 10 14 10 14; -fx-background-radius: 10; -fx-border-color: #CBD5E1; -fx-border-radius: 10;");
        distanceInfoCard.setMaxSize(VBox.USE_PREF_SIZE, VBox.USE_PREF_SIZE);
        distanceInfoCard.setVisible(false);
        StackPane.setAlignment(distanceInfoCard, Pos.BOTTOM_LEFT);
        StackPane.setMargin(distanceInfoCard, new Insets(0, 0, 16, 16));

        Button zoomInBtn = new Button("+");
        Button zoomOutBtn = new Button("-");
        Button resetBtn = new Button("⌂");
        String btnStyle = "-fx-background-color: white; -fx-text-fill: #172B4D; -fx-font-weight: bold; -fx-font-size: 14px; -fx-min-width: 34; -fx-min-height: 34; -fx-background-radius: 6; -fx-border-color: #CBD5E1; -fx-border-radius: 6;";
        zoomInBtn.setStyle(btnStyle);
        zoomOutBtn.setStyle(btnStyle);
        resetBtn.setStyle(btnStyle);

        zoomInBtn.setOnAction(e -> mapPane.zoomIn());
        zoomOutBtn.setOnAction(e -> mapPane.zoomOut());
        resetBtn.setOnAction(e -> mapPane.resetView());

        VBox zoomControls = new VBox(6, zoomInBtn, zoomOutBtn, resetBtn);
        zoomControls.setMaxSize(VBox.USE_PREF_SIZE, VBox.USE_PREF_SIZE);
        StackPane.setAlignment(zoomControls, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(zoomControls, new Insets(0, 16, 56, 0));

        mapContainer.getChildren().addAll(mapPane, distanceInfoCard, zoomControls);

        Label mapHintLabel = new Label("Left-click: Destination  •  Right-click: Start");
        mapHintLabel.setStyle(
                "-fx-background-color: rgba(255, 255, 255, 0.92);" +
                "-fx-text-fill: #334155;" +
                "-fx-font-size: 11.5px;" +
                "-fx-font-weight: bold;" +
                "-fx-padding: 6 12 6 12;" +
                "-fx-background-radius: 8;" +
                "-fx-border-color: #CBD5E1;" +
                "-fx-border-radius: 8;"
        );
        mapHintLabel.setMouseTransparent(true);
        StackPane.setAlignment(mapHintLabel, javafx.geometry.Pos.BOTTOM_RIGHT);
        StackPane.setMargin(mapHintLabel, new javafx.geometry.Insets(0, 14, 14, 0));
        mapContainer.getChildren().add(mapHintLabel);
    }

    private VBox createMetricColumn(String title, Label valueLabel) {
        Label titleLbl = new Label(title);
        titleLbl.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");
        return new VBox(2, titleLbl, valueLabel);
    }

    private void loadMapDataAsync() {
        CompletableFuture.supplyAsync(() -> {
            MapDataLoader loader = new MapDataLoader();
            return loader.loadBilkentMap();
        }).thenAccept(graph -> Platform.runLater(() -> {
            if (mapContainer.getScene() == null) return;
            if (graph.getLocations().isEmpty()) {
                routeSummaryLabel.setText("Map could not be loaded. Reopen Navigation to retry.");
                return;
            }
            this.campusGraph = graph;
            mapPane.setGraph(graph);

            List<Location> pois = graph.getNamedPOIs();
            updatingSelection = true;
            startComboBox.setItems(FXCollections.observableArrayList(pois));
            targetComboBox.setItems(FXCollections.observableArrayList(pois));

            Location initialStart = null;
            if (!pois.isEmpty()) {
                initialStart = loadSavedDefaultLocation(graph);
                if (initialStart == null) {
                    initialStart = pois.get(0);
                }
                startComboBox.setValue(initialStart);
                mapPane.setSelectedEndpoints(initialStart, null);
            }
            updatingSelection = false;
            routeSummaryLabel.setText(initialStart != null
                    ? "Map ready • Start: " + initialStart.getName()
                    : "Map ready (" + pois.size() + " locations loaded)");

            Course pendingCourse = (Course) mapContainer.getScene().getProperties().remove(Course.class);
            if (pendingCourse != null) {
                routeToCourse(pendingCourse, null);
                return;
            }

            Long pendingTargetId = (Long) mapContainer.getScene().getProperties().remove(FavoritePlaceService.class);
            if (pendingTargetId != null) {
                Location favTarget = graph.getLocation(pendingTargetId);
                if (favTarget != null) {
                    targetComboBox.setValue(favTarget);
                }
            }
        }));
    }

    @FXML
    protected void handleRouteToNextClass() {
        if (campusGraph == null) {
            return;
        }
        Scene scene = mapContainer.getScene();
        if (scene == null || !(scene.getProperties().get(CourseService.class) instanceof CourseService courseService)) {
            routeSummaryLabel.setText("Sign in to route to your next scheduled class.");
            return;
        }

        routeSummaryLabel.setText("Checking your schedule...");
        courseService.loadCourses().whenComplete((courses, error) -> Platform.runLater(() -> {
            if (mapContainer.getScene() != scene) return;
            if (error != null || courses == null) {
                routeSummaryLabel.setText("Could not load schedule. Open Schedule tab to refresh.");
                return;
            }
            var status = ScheduleCalculator.calculate(courses);
            if (status.nextCourse() == null) {
                routeSummaryLabel.setText("No upcoming class found in your schedule.");
                return;
            }
            routeToCourse(status.nextCourse(), status.minutesRemaining());
        }));
    }

    private void routeToCourse(Course course, Long minutesRemaining) {
        Location building = ScheduleRouteService.resolveBuildingLocation(campusGraph, course.getLocation());
        if (building == null) {
            routeSummaryLabel.setText("Could not match classroom '" + course.getLocation() + "' (" + course.getName() + ") to a campus building.");
            return;
        }

        Location start = startComboBox.getValue();
        if (start == null) {
            routeSummaryLabel.setText("Select a start location first.");
            return;
        }

        updatingSelection = true;
        targetComboBox.setValue(building);
        updatingSelection = false;

        List<Location> path = campusGraph.findShortestPath(start.getId(), building.getId());
        displayRouteResult(path, start, building);

        String timeNote = (minutesRemaining != null)
                ? " • Starts in " + ScheduleCalculator.formatRemaining(minutesRemaining)
                : "";
        routeSummaryLabel.setText(course.getName() + " (" + course.getLocation() + ") → " + routeSummaryLabel.getText() + timeNote);
    }

    @FXML
    protected void handleSwapLocations() {
        Location currentStart = startComboBox.getValue();
        Location currentTarget = targetComboBox.getValue();

        updatingSelection = true;
        startComboBox.setValue(currentTarget);
        targetComboBox.setValue(currentStart);
        updatingSelection = false;

        onEndpointsChanged();
    }

    @FXML
    protected void handleCalculateRoute() {
        if (campusGraph == null) {
            return;
        }
        Location start = startComboBox.getValue();
        Location target = targetComboBox.getValue();

        if (start == null || target == null) {
            routeSummaryLabel.setText("Please select both a start location and a destination.");
            return;
        }
        if (start.getId() == target.getId()) {
            routeSummaryLabel.setText("Start and destination cannot be the same.");
            return;
        }

        List<Location> path = campusGraph.findShortestPath(start.getId(), target.getId());
        displayRouteResult(path, start, target);
    }

    @FXML
    protected void handleSaveTargetAsFavorite() {
        Location target = targetComboBox.getValue();
        if (target == null) {
            routeSummaryLabel.setText("Select a destination first to save as favorite.");
            return;
        }
        try {
            favoriteService.addFavorite(target, "");
            routeSummaryLabel.setText("★ " + target.getName() + " saved to favorites!");
        } catch (IOException e) {
            routeSummaryLabel.setText("Could not save favorite.");
        }
    }

    @FXML
    protected void handleNearestCafe() {
        findNearestByType(LocationType.CAFE_DINING, "cafe");
    }

    @FXML
    protected void handleNearestBuilding() {
        findNearestByType(LocationType.ACADEMIC_BUILDING, "academic building");
    }

    @FXML
    protected void handleNearestDorm() {
        findNearestByType(LocationType.DORM, "dormitory");
    }

    @FXML
    protected void handleNearestRing() {
        findNearestByType(LocationType.RING_STOP, "ring stop");
    }

    @FXML
    protected void handleNearestLibrary() {
        findNearestByType(LocationType.LIBRARY, "library");
    }

    @FXML
    protected void handleNearestSmokingArea() {
        findNearestByType(LocationType.SMOKING_AREA, "smoking area");
    }

    private void findNearestByType(LocationType type, String label) {
        if (campusGraph == null) {
            return;
        }
        Location start = startComboBox.getValue();
        if (start == null) {
            routeSummaryLabel.setText("Select a start location first.");
            return;
        }

        List<Location> path = campusGraph.findPathtoNearestSearchedLocation(start.getId(), type);
        if (path.isEmpty()) {
            routeSummaryLabel.setText("No reachable " + label + " found.");
            return;
        }
        Location destination = path.get(path.size() - 1);
        updatingSelection = true;
        targetComboBox.setValue(destination);
        updatingSelection = false;
        displayRouteResult(path, start, destination);
    }

    private void displayRouteResult(List<Location> path, Location start, Location target) {
        double directMeters = calculator.realDistance(start, target);
        String directFormatted = formatDistance(directMeters);

        cardTitleLabel.setText(start.getName() + "  →  " + target.getName());
        directDistanceValueLabel.setText(directFormatted);
        distanceInfoCard.setVisible(true);

        if (path == null || path.isEmpty()) {
            mapPane.setSelectedEndpoints(start, target);
            mapPane.setActiveRoute(null);
            walkingDistanceValueLabel.setText("No path");
            durationValueLabel.setText("-");
            stepsValueLabel.setText("-");
            routeSummaryLabel.setText(String.format("%s → %s | Direct distance: %s (no walking path)", start.getName(), target.getName(), directFormatted));
            return;
        }

        double totalMeters = 0;
        for (int i = 0; i < path.size() - 1; i++) {
            totalMeters += calculator.realDistance(path.get(i), path.get(i + 1));
        }

        int minutes = Math.max(1, (int) Math.round(totalMeters / 75.0));
        int steps = (int) Math.round(totalMeters / 0.75);
        String walkFormatted = formatDistance(totalMeters);

        int gaps = campusGraph.countSegments(path, Edge.Kind.ESTIMATED_GAP);
        int access = campusGraph.countSegments(path, Edge.Kind.POI_ACCESS);
        walkingDistanceValueLabel.setText((gaps > 0 || access > 0 ? "~" : "") + walkFormatted);
        if (gaps > 0) {
            cardTitleLabel.setText("Unverified route • check dashed links on site");
        } else if (access > 0) {
            cardTitleLabel.setText(start.getName() + " → " + target.getName() + " (estimated access)");
        }
        durationValueLabel.setText("~" + minutes + " min");
        stepsValueLabel.setText("~" + steps);

        mapPane.setActiveRoute(path);
        String summary = String.format("%s → %s | Est. walk: %s (~%d min) • Direct: %s",
                start.getName(), target.getName(), walkFormatted, minutes, directFormatted);
        if (gaps > 0) {
            summary = "UNVERIFIED ROUTE (" + gaps + " road gaps) • Check dashed links on site | " + summary;
        } else if (access > 0) {
            summary += " • Dashed access approximate";
        }
        routeSummaryLabel.setText(summary);
    }

    private String formatDistance(double meters) {
        if (meters >= 1000.0) {
            return String.format("%.2f km", meters / 1000.0);
        }
        return String.format("%.0f m", meters);
    }

    private void refreshFriendRequestBadge() {
        Scene scene = friendsButton.getScene();
        if (scene == null || loadingRequests) {
            return;
        }
        Object sessionService = scene.getProperties().get(FriendRequestService.class);
        if (!(sessionService instanceof FriendRequestService requestService)) {
            return;
        }
        loadingRequests = true;
        int currentGeneration = notificationGeneration;

        requestService.listIncomingRequests().whenComplete((requests, error) -> Platform.runLater(() -> {
            if (currentGeneration != notificationGeneration) {
                return;
            }
            loadingRequests = false;
            if (error == null) {
                int count = requests.size();
                friendRequestBadge.setText(String.valueOf(count));
                friendRequestBadge.setVisible(count > 0);
                friendRequestBadge.setManaged(count > 0);
            }
        }));
    }

    @FXML
    protected void handleSaveDefaultStart() {
        Location current = startComboBox.getValue();
        if (current == null) {
            routeSummaryLabel.setText("Select a start location first.");
            return;
        }
        try {
            java.nio.file.Files.createDirectories(myLocationPath.getParent());
            java.nio.file.Files.writeString(myLocationPath, String.valueOf(current.getId()));
            routeSummaryLabel.setText("📍 Saved '" + current.getName() + "' as your default start location.");
        } catch (IOException e) {
            routeSummaryLabel.setText("Could not save default location.");
        }
    }

    @FXML
    protected void handleUseSavedStart() {
        if (campusGraph == null) {
            return;
        }
        Location saved = loadSavedDefaultLocation(campusGraph);
        if (saved == null) {
            routeSummaryLabel.setText("No default location saved yet. Pick one and click 'Set Current Start as My Default'.");
            return;
        }
        startComboBox.setValue(saved);
        routeSummaryLabel.setText("📍 Start set to saved location: " + saved.getName());
    }

    @FXML
    protected void refreshStartFavoritesMenu() {
        if (favoritesStartMenu == null) {
            return;
        }
        favoritesStartMenu.getItems().clear();
        var favorites = favoriteService.getAllFavorites();
        if (favorites.isEmpty()) {
            javafx.scene.control.MenuItem emptyItem = new javafx.scene.control.MenuItem("No favorites yet");
            emptyItem.setDisable(true);
            favoritesStartMenu.getItems().add(emptyItem);
            return;
        }
        for (var fav : favorites) {
            javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem("★ " + fav.getName());
            item.setOnAction(e -> {
                if (campusGraph != null) {
                    Location loc = campusGraph.getLocation(fav.getLocationId());
                    if (loc != null) {
                        startComboBox.setValue(loc);
                    }
                }
            });
            favoritesStartMenu.getItems().add(item);
        }
    }

    private Location loadSavedDefaultLocation(CampusGraph graph) {
        try {
            if (java.nio.file.Files.exists(myLocationPath)) {
                long id = Long.parseLong(java.nio.file.Files.readString(myLocationPath).trim());
                return graph.getLocation(id);
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}
