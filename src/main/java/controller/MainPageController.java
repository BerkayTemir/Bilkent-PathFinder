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
import service.FriendRequestService;

public class MainPageController {

    @FXML private Button navigationButton;
    @FXML private Button favoritePlacesButton;
    @FXML private Button scheduleButton;
    @FXML private Button friendsButton;

    @FXML private StackPane mapContainer;
    @FXML private ComboBox<Location> startComboBox;
    @FXML private ComboBox<Location> targetComboBox;
    @FXML private Label routeSummaryLabel;

    @FXML private Label friendRequestBadge;
    private Timeline notificationTimer;
    private boolean loadingRequests;
    private int notificationGeneration;

    private CampusGraph campusGraph;
    private CampusMapPane mapPane;
    private final Calculator calculator = new Calculator();

    private void updateFriendRequestBadge(int count) {
        friendRequestBadge.setText(String.valueOf(count));
        friendRequestBadge.setVisible(count > 0);
        friendRequestBadge.setManaged(count > 0);
    }

    @FXML
    protected void showFriends() throws IOException {
        Parent friendsView = FXMLLoader.load(getClass().getResource("/FriendsPageView.fxml"));
        var scene = friendsButton.getScene();
        scene.setRoot(friendsView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Friends");
    }

    @FXML
    protected void showSchedule() throws IOException {
        Parent scheduleView = FXMLLoader.load(getClass().getResource("/ScheduleView.fxml"));
        var scene = scheduleButton.getScene();
        scene.setRoot(scheduleView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Schedule");
    }

    @FXML
    protected void showNavigation() throws IOException {
        Parent mainView = FXMLLoader.load(getClass().getResource("/MainView.fxml"));
        var scene = navigationButton.getScene();
        scene.setRoot(mainView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Navigation");
    }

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

                notificationTimer = new Timeline(
                        new KeyFrame(Duration.seconds(5), event -> refreshFriendRequestBadge())
                );
                notificationTimer.setCycleCount(Timeline.INDEFINITE);
                notificationTimer.play();
            }
        });
    }

    private void setupMapComponent() {
        mapPane = new CampusMapPane();

        // Haritadaki bir noktaya doğrudan tıklanınca rota hesapla
        mapPane.setOnLocationSelected(clickedTarget -> {
            targetComboBox.setValue(clickedTarget);
            handleCalculateRoute();
        });

        // Sağ alt köşeye Zoom (+ / - / Sıfırla) butonları ekle
        Button zoomInBtn = new Button("+");
        Button zoomOutBtn = new Button("-");
        Button resetBtn = new Button("⌂");
        String zoomBtnStyle = "-fx-background-color: white; -fx-border-color: #CBD5E1; -fx-font-weight: bold; -fx-min-width: 32; -fx-min-height: 32; -fx-background-radius: 6; -fx-border-radius: 6;";
        zoomInBtn.setStyle(zoomBtnStyle);
        zoomOutBtn.setStyle(zoomBtnStyle);
        resetBtn.setStyle(zoomBtnStyle);

        zoomInBtn.setOnAction(e -> mapPane.zoomIn());
        zoomOutBtn.setOnAction(e -> mapPane.zoomOut());
        resetBtn.setOnAction(e -> mapPane.resetView());

        VBox zoomControls = new VBox(6, zoomInBtn, zoomOutBtn, resetBtn);
        zoomControls.setPickOnBounds(false);
        zoomControls.setAlignment(Pos.BOTTOM_RIGHT);
        StackPane.setMargin(zoomControls, new Insets(16));

        mapContainer.getChildren().setAll(mapPane, zoomControls);
    }

    private void loadMapDataAsync() {
        CompletableFuture.supplyAsync(() -> new MapDataLoader().loadBilkentMap())
                .thenAccept(graph -> Platform.runLater(() -> {
                    this.campusGraph = graph;
                    mapPane.setGraph(graph);

                    List<Location> pois = graph.getNamedPOIs();
                    startComboBox.setItems(FXCollections.observableArrayList(pois));
                    targetComboBox.setItems(FXCollections.observableArrayList(pois));

                    if (!pois.isEmpty()) {
                        startComboBox.setValue(pois.get(0));
                    }
                    routeSummaryLabel.setText("Harita hazır (" + pois.size() + " konum yüklendi)");
                }));
    }

    @FXML
    protected void handleCalculateRoute() {
        if (campusGraph == null) {
            return;
        }
        Location start = startComboBox.getValue();
        Location target = targetComboBox.getValue();

        if (start == null || target == null) {
            routeSummaryLabel.setText("Lütfen başlangıç ve hedef seçin.");
            return;
        }

        List<Location> route = campusGraph.findShortestPath(start.getId(), target.getId());
        displayRouteResult(route, target.getName());
    }

    @FXML
    protected void handleNearestCafe() {
        findNearestByType(LocationType.CAFE_DINING, "Kafe");
    }

    @FXML
    protected void handleNearestBuilding() {
        findNearestByType(LocationType.ACADEMIC_BUILDING, "Akademik Bina");
    }

    @FXML
    protected void handleNearestDorm() {
        findNearestByType(LocationType.DORM, "Yurt");
    }

    @FXML
    protected void handleNearestRing() {
        findNearestByType(LocationType.RING_STOP, "Ring Durağı");
    }

    private void findNearestByType(LocationType type, String label) {
        if (campusGraph == null) {
            return;
        }
        Location start = startComboBox.getValue();
        long startId = (start != null) ? start.getId() : 2190672611L;

        List<Location> route = campusGraph.findPathtoNearestSearchedLocation(startId, type);
        if (route.isEmpty()) {
            routeSummaryLabel.setText("Yakında " + label + " bulunamadı.");
            mapPane.setActiveRoute(List.of());
            return;
        }
        Location found = route.get(route.size() - 1);
        targetComboBox.setValue(found);
        displayRouteResult(route, found.getName());
    }

    private void displayRouteResult(List<Location> route, String destinationName) {
        if (route.isEmpty()) {
            routeSummaryLabel.setText("Bu iki nokta arasında yürüyüş rotası bulunamadı.");
            mapPane.setActiveRoute(List.of());
            return;
        }
        double totalMeters = 0;
        for (int i = 0; i < route.size() - 1; i++) {
            totalMeters += calculator.realDistance(route.get(i), route.get(i + 1));
        }
        int minutes = Math.max(1, (int) Math.round(totalMeters / 80.0));
        routeSummaryLabel.setText("Hedef: " + destinationName + " • " + (int) totalMeters + " m (~" + minutes + " dk)");
        mapPane.setActiveRoute(route);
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

        requestService.listIncomingRequests()
                .whenComplete((requests, error) -> Platform.runLater(() -> {
                    if (currentGeneration != notificationGeneration) {
                        return;
                    }
                    loadingRequests = false;
                    if (error == null) {
                        updateFriendRequestBadge(requests.size());
                    }
                }));
    }
}