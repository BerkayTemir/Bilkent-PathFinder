package controller;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.util.Duration;
import map.CampusGraph;
import map.Location;
import map.MapDataLoader;
import service.CourseService;
import service.FavoritePlaceService;
import service.FriendRequestService;

public class ProfileController {

    @FXML private Button navigationButton;
    @FXML private Button favoritePlacesButton;
    @FXML private Button scheduleButton;
    @FXML private Button friendsButton;
    @FXML private Button profileButton;
    @FXML private Label friendRequestBadge;

    @FXML private Label statusLabel;
    @FXML private Label currentDefaultLabel;
    @FXML private Label favoritesCountLabel;
    @FXML private Label coursesCountLabel;
    @FXML private TextField locationFilterField;
    @FXML private ComboBox<Location> defaultLocationComboBox;

    private final FavoritePlaceService favoriteService = new FavoritePlaceService();
    private CampusGraph campusGraph;
    private List<Location> allLocations = new ArrayList<>();

    private Timeline notificationTimer;
    private boolean loadingRequests;
    private int notificationGeneration;

    @FXML
    private void initialize() {
        favoritesCountLabel.setText(favoriteService.getAllFavorites().size() + " saved");
        locationFilterField.textProperty().addListener((obs, oldVal, newVal) -> filterLocations(newVal));

        loadMapAndSavedLocationAsync();

        profileButton.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (notificationTimer != null) {
                notificationTimer.stop();
            }
            notificationGeneration++;
            loadingRequests = false;

            if (newScene != null) {
                refreshFriendRequestBadge();
                loadCourseCount(newScene);
                notificationTimer = new Timeline(new KeyFrame(Duration.seconds(5), e -> refreshFriendRequestBadge()));
                notificationTimer.setCycleCount(Timeline.INDEFINITE);
                notificationTimer.play();
            }
        });
    }

    private void loadMapAndSavedLocationAsync() {
        CompletableFuture.supplyAsync(() -> new MapDataLoader().loadBilkentMap())
                .thenAccept(graph -> Platform.runLater(() -> {
                    this.campusGraph = graph;
                    this.allLocations = graph.getNamedPOIs();
                    defaultLocationComboBox.setItems(FXCollections.observableArrayList(allLocations));

                    Location saved = readSavedLocation(graph);
                    if (saved != null) {
                        currentDefaultLabel.setText(saved.getName());
                        defaultLocationComboBox.setValue(saved);
                    } else {
                        currentDefaultLabel.setText("Not set yet");
                    }
                }));
    }

    private void loadCourseCount(Scene scene) {
        if (scene.getProperties().get(CourseService.class) instanceof CourseService courseService) {
            courseService.loadCourses().whenComplete((courses, error) -> Platform.runLater(() -> {
                if (error == null && courses != null) {
                    coursesCountLabel.setText(courses.size() + " courses");
                }
            }));
        }
    }

    private void filterLocations(String query) {
        if (allLocations.isEmpty()) {
            return;
        }
        String q = (query == null) ? "" : query.trim().toLowerCase();
        if (q.isEmpty()) {
            defaultLocationComboBox.setItems(FXCollections.observableArrayList(allLocations));
            return;
        }
        List<Location> filtered = allLocations.stream()
                .filter(loc -> loc.getName().toLowerCase().contains(q))
                .collect(Collectors.toList());
        defaultLocationComboBox.setItems(FXCollections.observableArrayList(filtered));
        if (!filtered.isEmpty()) {
            defaultLocationComboBox.setValue(filtered.get(0));
        }
    }

    @FXML
    protected void handleSaveDefaultLocation() {
        Location selected = defaultLocationComboBox.getValue();
        if (selected == null) {
            statusLabel.setText("Please select a campus location first.");
            return;
        }
        try {
            Files.writeString(MainPageController.MY_LOCATION_PATH, String.valueOf(selected.getId()));
            currentDefaultLabel.setText(selected.getName());
            statusLabel.setText("📍 Default start location saved: " + selected.getName());
        } catch (IOException e) {
            statusLabel.setText("Could not save location file.");
        }
    }

    @FXML
    protected void handleSaveAndOpenMap() throws IOException {
        Location selected = defaultLocationComboBox.getValue();
        if (selected == null) {
            statusLabel.setText("Please select a campus location first.");
            return;
        }
        Files.writeString(MainPageController.MY_LOCATION_PATH, String.valueOf(selected.getId()));
        showNavigation();
    }

    @FXML
    protected void handleClearDefaultLocation() {
        try {
            Files.deleteIfExists(MainPageController.MY_LOCATION_PATH);
            currentDefaultLabel.setText("Not set yet");
            defaultLocationComboBox.setValue(null);
            statusLabel.setText("Default start location cleared.");
        } catch (IOException e) {
            statusLabel.setText("Could not clear saved location.");
        }
    }

    private Location readSavedLocation(CampusGraph graph) {
        try {
            if (Files.exists(MainPageController.MY_LOCATION_PATH)) {
                long id = Long.parseLong(Files.readString(MainPageController.MY_LOCATION_PATH).trim());
                return graph.getLocation(id);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @FXML
    protected void showNavigation() throws IOException {
        Parent mainView = FXMLLoader.load(getClass().getResource("/MainView.fxml"));
        var scene = navigationButton.getScene();
        scene.setRoot(mainView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Navigation");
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