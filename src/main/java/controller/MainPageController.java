package controller;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import map.Calculator;
import map.CampusGraph;
import map.CampusMapPane;
import map.Location;
import map.LocationType;
import map.MapDataLoader;
import service.FavoritePlaceService;
import service.FriendRequestService;

public class MainPageController {

    @FXML private Button navigationButton;
    @FXML private Button favoritePlacesButton;
    @FXML private Button scheduleButton;
    @FXML private Button friendsButton;
    @FXML private Label friendRequestBadge;

    @FXML private StackPane mapContainer;
    @FXML private ComboBox<Location> startComboBox;
    @FXML private ComboBox<Location> targetComboBox;
    @FXML private Label routeSummaryLabel;

    private CampusMapPane mapPane;
    private CampusGraph campusGraph;
    private final Calculator calculator = new Calculator();
    private final FavoritePlaceService favoriteService = new FavoritePlaceService();

    private Timeline notificationTimer;
    private boolean loadingRequests;
    private int notificationGeneration;

    @FXML
    private void initialize() {
        setupMapComponent();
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

    private void setupMapComponent() {
        mapPane = new CampusMapPane();

        mapPane.setOnLocationSelected(loc -> {
            targetComboBox.setValue(loc);
            if (startComboBox.getValue() != null) {
                handleCalculateRoute();
            } else {
                routeSummaryLabel.setText("Selected destination: " + loc.getName());
            }
        });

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
        StackPane.setMargin(zoomControls, new Insets(0, 16, 16, 0));

        mapContainer.getChildren().addAll(mapPane, zoomControls);
    }

    private void loadMapDataAsync() {
        CompletableFuture.supplyAsync(() -> {
            MapDataLoader loader = new MapDataLoader();
            return loader.loadBilkentMap();
        }).thenAccept(graph -> Platform.runLater(() -> {
            this.campusGraph = graph;
            mapPane.setGraph(graph);

            List<Location> pois = graph.getNamedPOIs();
            startComboBox.setItems(FXCollections.observableArrayList(pois));
            targetComboBox.setItems(FXCollections.observableArrayList(pois));

            if (!pois.isEmpty()) {
                startComboBox.setValue(pois.get(0));
            }
            routeSummaryLabel.setText("Map ready (" + pois.size() + " locations loaded)");

            Long pendingTargetId = FavoritePlaceService.consumePendingTargetLocationId();
            if (pendingTargetId != null) {
                Location favTarget = graph.getLocation(pendingTargetId);
                if (favTarget != null) {
                    targetComboBox.setValue(favTarget);
                    handleCalculateRoute();
                }
            }
        }));
    }

    @FXML
    protected void handleSwapLocations() {
        Location currentStart = startComboBox.getValue();
        Location currentTarget = targetComboBox.getValue();

        startComboBox.setValue(currentTarget);
        targetComboBox.setValue(currentStart);

        if (currentStart != null && currentTarget != null) {
            handleCalculateRoute();
        }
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
        favoriteService.addFavorite(target, "");
        routeSummaryLabel.setText("★ " + target.getName() + " saved to favorites!");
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
        targetComboBox.setValue(destination);
        displayRouteResult(path, start, destination);
    }

    private void displayRouteResult(List<Location> path, Location start, Location target) {
        if (path == null || path.isEmpty()) {
            mapPane.setActiveRoute(null);
            routeSummaryLabel.setText("No walking route found between these locations.");
            return;
        }

        double totalMeters = 0;
        for (int i = 0; i < path.size() - 1; i++) {
            totalMeters += calculator.realDistance(path.get(i), path.get(i + 1));
        }

        int minutes = Math.max(1, (int) Math.round(totalMeters / 75.0));
        mapPane.setActiveRoute(path);
        routeSummaryLabel.setText(String.format("%s → %s | %.0f m (~%d min)", start.getName(), target.getName(), totalMeters, minutes));
    }

    @FXML
    protected void showFavoritePlaces() throws IOException {
        Parent favView = FXMLLoader.load(getClass().getResource("/FavoritePlacesView.fxml"));
        var scene = favoritePlacesButton.getScene();
        scene.setRoot(favView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Favorite Places");
    }

    @FXML
    protected void showSchedule() throws IOException {
        Parent scheduleView = FXMLLoader.load(getClass().getResource("/ScheduleView.fxml"));
        var scene = scheduleButton.getScene();
        scene.setRoot(scheduleView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Schedule");
    }

    @FXML
    protected void showFriends() throws IOException {
        Parent friendsView = FXMLLoader.load(getClass().getResource("/FriendsPageView.fxml"));
        var scene = friendsButton.getScene();
        scene.setRoot(friendsView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Friends");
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
}