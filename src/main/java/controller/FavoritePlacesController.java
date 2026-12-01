package controller;

import java.io.IOException;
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
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import map.Location;
import map.MapDataLoader;
import model.FavoritePlace;
import service.FavoritePlaceService;
import service.FriendRequestService;

public class FavoritePlacesController {

    @FXML private Button navigationButton;
    @FXML private Button favoritePlacesButton;
    @FXML private Button scheduleButton;
    @FXML private Button friendsButton;
    @FXML private Label friendRequestBadge;

    @FXML private Label statusLabel;
    @FXML private TextField filterField;
    @FXML private ComboBox<Location> locationComboBox;
    @FXML private TextField noteField;
    @FXML private VBox favoritesListContainer;

    private final FavoritePlaceService favoriteService = new FavoritePlaceService();
    private List<Location> allNamedLocations = new ArrayList<>();

    private Timeline notificationTimer;
    private boolean loadingRequests;
    private int notificationGeneration;

    @FXML
    private void initialize() {
        renderFavoritesList();
        loadLocationsAsync();

        filterField.textProperty().addListener((obs, oldVal, newVal) -> filterLocations(newVal));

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

    private void loadLocationsAsync() {
        CompletableFuture.supplyAsync(() -> new MapDataLoader().loadBilkentMap().getNamedPOIs())
                .thenAccept(pois -> Platform.runLater(() -> {
                    allNamedLocations = pois;
                    locationComboBox.setItems(FXCollections.observableArrayList(pois));
                }));
    }

    private void filterLocations(String query) {
        if (allNamedLocations.isEmpty()) {
            return;
        }
        String q = (query == null) ? "" : query.trim().toLowerCase();
        if (q.isEmpty()) {
            locationComboBox.setItems(FXCollections.observableArrayList(allNamedLocations));
            return;
        }
        List<Location> filtered = allNamedLocations.stream()
                .filter(loc -> loc.getName().toLowerCase().contains(q))
                .collect(Collectors.toList());
        locationComboBox.setItems(FXCollections.observableArrayList(filtered));
        if (!filtered.isEmpty()) {
            locationComboBox.setValue(filtered.get(0));
        }
    }

    @FXML
    protected void handleAddFavorite() {
        Location selected = locationComboBox.getValue();
        if (selected == null) {
            statusLabel.setText("Please select a location from the list first.");
            return;
        }
        favoriteService.addFavorite(selected, noteField.getText());
        noteField.clear();
        statusLabel.setText("★ " + selected.getName() + " added to favorites.");
        renderFavoritesList();
    }

    private void renderFavoritesList() {
        List<FavoritePlace> favorites = favoriteService.getAllFavorites();
        favoritesListContainer.getChildren().clear();

        if (favorites.isEmpty()) {
            Label emptyLabel = new Label("No favorite places added yet. Select one above or star a destination on the map.");
            emptyLabel.setStyle("-fx-text-fill: #64748B; -fx-font-size: 13px; -fx-padding: 20;");
            favoritesListContainer.getChildren().add(emptyLabel);
            return;
        }

        for (FavoritePlace fav : favorites) {
            favoritesListContainer.getChildren().add(createFavoriteCard(fav));
        }
    }

    private HBox createFavoriteCard(FavoritePlace fav) {
        HBox card = new HBox(12);
        card.setAlignment(Pos.CENTER_LEFT);
        card.setStyle("-fx-background-color: white; -fx-padding: 14 16 14 16; -fx-background-radius: 10; -fx-border-color: #DCE4EE; -fx-border-radius: 10;");

        VBox infoBox = new VBox(4);
        HBox titleRow = new HBox(8);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        Label nameLabel = new Label("★ " + fav.getName());
        nameLabel.setStyle("-fx-text-fill: #172B4D; -fx-font-size: 14px; -fx-font-weight: bold;");

        Label typeBadge = new Label(formatTypeLabel(fav.getType()));
        typeBadge.setStyle("-fx-background-color: #EFF6FF; -fx-text-fill: #1E3A8A; -fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 2 8 2 8; -fx-background-radius: 12;");

        titleRow.getChildren().addAll(nameLabel, typeBadge);
        infoBox.getChildren().add(titleRow);

        if (fav.getCustomNote() != null && !fav.getCustomNote().isEmpty()) {
            Label noteLabel = new Label(fav.getCustomNote());
            noteLabel.setStyle("-fx-text-fill: #475569; -fx-font-size: 12px;");
            infoBox.getChildren().add(noteLabel);
        }

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button routeBtn = new Button("Show Route on Map");
        routeBtn.setStyle("-fx-background-color: #3B6FC4; -fx-text-fill: white; -fx-font-weight: bold; -fx-background-radius: 6; -fx-padding: 6 12 6 12;");
        routeBtn.setOnAction(e -> {
            FavoritePlaceService.setPendingTargetLocationId(fav.getLocationId());
            try {
                showNavigation();
            } catch (IOException ex) {
                statusLabel.setText("Could not open map view.");
            }
        });

        Button deleteBtn = new Button("Remove");
        deleteBtn.setStyle("-fx-background-color: #FEE2E2; -fx-text-fill: #B91C1C; -fx-background-radius: 6; -fx-padding: 6 12 6 12;");
        deleteBtn.setOnAction(e -> {
            favoriteService.removeFavorite(fav.getLocationId());
            statusLabel.setText(fav.getName() + " removed from favorites.");
            renderFavoritesList();
        });

        card.getChildren().addAll(infoBox, spacer, routeBtn, deleteBtn);
        return card;
    }

    private String formatTypeLabel(String rawType) {
        if (rawType == null) {
            return "Location";
        }
        return switch (rawType) {
            case "CAFE_DINING" -> "Cafe & Dining";
            case "ACADEMIC_BUILDING" -> "Academic Building";
            case "DORM" -> "Dormitory";
            case "LIBRARY" -> "Library";
            case "RING_STOP" -> "Ring Stop";
            case "SMOKING_AREA" -> "Smoking Area";
            default -> "Campus Point";
        };
    }

    @FXML
    protected void showNavigation() throws IOException {
        Parent mainView = FXMLLoader.load(getClass().getResource("/MainView.fxml"));
        var scene = navigationButton.getScene();
        scene.setRoot(mainView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Navigation");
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

    @FXML
    protected void showProfile() throws IOException {
        Parent profileView = FXMLLoader.load(getClass().getResource("/ProfileView.fxml"));
        var scene = navigationButton.getScene();
        scene.setRoot(profileView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Profile");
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