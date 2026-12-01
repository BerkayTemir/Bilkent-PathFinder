package controller;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import service.CourseService;
import service.FriendRequestService;
import service.ScheduleCalculator;

public class FriendsController {

    @FXML private Button navigationButton;
    @FXML private Button favoritePlacesButton;
    @FXML private Button scheduleButton;
    @FXML private Button friendsButton;
    @FXML private Button addFriendButton;

    private Timeline statusTimer;
    private boolean refreshing;
    private int generation;

        @FXML private VBox incomingRequestsList;
        @FXML private VBox friendsList;

       @FXML
        private void initialize() {
            incomingRequestsList.sceneProperty().addListener((observable, oldScene, newScene) -> {
                if (statusTimer != null) statusTimer.stop();
                generation++;
                refreshing = false;
                if (newScene != null) {
                    int currentGeneration = generation;
                    Platform.runLater(() -> {
                        if (currentGeneration == generation) loadIncomingRequests();
                    });
                    statusTimer = new Timeline(new KeyFrame(Duration.seconds(30), event -> refreshFriends()));
                    statusTimer.setCycleCount(Timeline.INDEFINITE);
                    statusTimer.play();
                }
            });
        }

        private void loadIncomingRequests() {
            Scene scene = incomingRequestsList.getScene();
            if (scene == null) {
                return;
            }

            Object sessionService = scene.getProperties().get(FriendRequestService.class);
            if (!(sessionService instanceof FriendRequestService requestService)) {
                incomingRequestsList.getChildren().setAll(
                        new Label("Friend requests are not available yet."));
                return;
            }
            refreshFriends();
            int requestGeneration = generation;
            requestService.listIncomingRequests().whenComplete((requests, error) ->
                    Platform.runLater(() -> {
                        if (requestGeneration != generation) return;
                        var rows = incomingRequestsList.getChildren();
                        rows.clear();

                        if (error != null) {
                            rows.add(new Label("Could not load requests."));
                            return;
                        }

                        if (requests.isEmpty()) {
                            rows.add(new Label("No incoming requests."));
                            return;
                        }

                        for (var request : requests) {
                            rows.add(createRequestRow(request, requestService));
                        }
                    }));
    }
    @FXML
    private void refreshFriends() {
        Scene scene = friendsList.getScene();
        if (scene == null || refreshing) return;
        if (!(scene.getProperties().get(FriendRequestService.class) instanceof FriendRequestService requestService)) {
            friendsList.getChildren().setAll(new Label("Sign in to view friends."));
            return;
        }
        refreshing = true;
        int requestGeneration = generation;
        CompletableFuture<List<CourseService.FriendStatus>> statuses;
        if (scene.getProperties().get(CourseService.class) instanceof CourseService courseService) {
            statuses = courseService.listFriendStatuses().exceptionally(error -> List.of());
        } else {
            statuses = CompletableFuture.completedFuture(List.of());
        }
        requestService.listFriends().thenCombine(statuses, (usernames, presence) -> {
            Map<String, CourseService.FriendStatus> byName = new HashMap<>();
            for (var status : presence) byName.put(status.username(), status);
            return usernames.stream().map(name -> new CourseService.FriendStatus(name,
                    byName.containsKey(name) ? byName.get(name).available() : null,
                    byName.containsKey(name) ? byName.get(name).minutesUntilNext() : null,
                    byName.containsKey(name) ? byName.get(name).note() : "Status unavailable")).toList();
        }).whenComplete((friends, error) -> Platform.runLater(() -> {
            if (requestGeneration != generation) return;
            refreshing = false;
            var rows = friendsList.getChildren();
            rows.clear();
            if (error != null) {
                rows.add(new Label("Could not load friends. Refresh or sign in again."));
                return;
            }
            if (friends.isEmpty()) {
                rows.add(new Label("No friends yet."));
                return;
            }
            for (var friend : friends) {
                Label name = new Label(friend.username());
                name.setStyle("-fx-font-weight: bold; -fx-text-fill: #172B4D;");
                Label status = new Label(friend.available() == null ? friend.note()
                        : friend.available() ? "Available" : "Unavailable");
                status.setStyle(friend.available() == null ? "-fx-text-fill: #64748B;"
                        : friend.available() ? "-fx-text-fill: #166534; -fx-font-weight: bold;"
                        : "-fx-text-fill: #B91C1C; -fx-font-weight: bold;");
                Label next = new Label(friend.available() == null ? "" : friend.minutesUntilNext() == null
                        ? "No upcoming class" : "Next class in " + ScheduleCalculator.formatRemaining(friend.minutesUntilNext()));
                next.setWrapText(true);
                next.setStyle("-fx-text-fill: #475569;");
                MenuItem removeFriend = new MenuItem("Remove Friend");
                removeFriend.setStyle("-fx-text-fill: #DC2626;");

                    removeFriend.setOnAction(event -> {
                    removeFriend.setDisable(true);

                    requestService.removeFriend(friend.username())
                        .whenComplete((removed, removeError) ->
                            Platform.runLater(() -> {
                                if (removeError != null || !Boolean.TRUE.equals(removed)) {
                                    removeFriend.setDisable(false);
                                    removeFriend.setText("Retry Remove Friend");
                                    return;
                                }

                                refreshFriends();
                            }));
                });

                MenuButton options = new MenuButton("⋮");
                options.getItems().add(removeFriend);

                options.setStyle(
                    "-fx-background-color: transparent;" +
                    "-fx-font-size: 18px;" +
                    "-fx-cursor: hand;" +
                    "-fx-padding: 0;"
                );

                Region spacer = new Region();
                HBox.setHgrow(spacer, Priority.ALWAYS);

                HBox header = new HBox(8, name, spacer, options);
                header.setAlignment(Pos.CENTER_LEFT);

                VBox row = new VBox(4, header, status, next);
                row.setStyle("-fx-background-color: #F1F5F9; -fx-background-radius: 8; -fx-padding: 10;");
                rows.add(row);
            }
        }));
    }

    private HBox createRequestRow(FriendRequestService.IncomingRequest request ,  FriendRequestService requestService) {
        Label username = new Label(request.username());
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button accept = new Button("Accept");
        accept.setStyle("-fx-background-color: #3B6FC4; -fx-text-fill: white;"
                + "-fx-background-radius: 6; -fx-padding: 7 12;");

        Button delete = new Button("Delete");
        HBox row = new HBox(8, username, spacer, accept , delete);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setStyle("-fx-background-color: #F1F5F9;"
                + "-fx-background-radius: 8; -fx-padding: 8;");

        accept.setOnAction(event -> {
            accept.setDisable(true);
            delete.setDisable(true);
            accept.setText("Accepting…");

            requestService.acceptRequest(request.id()).whenComplete((accepted, error) ->
                    Platform.runLater(() -> {
                        if (error != null || !Boolean.TRUE.equals(accepted)) {
                            accept.setText("Retry");
                            accept.setDisable(false);
                            delete.setDisable(false);
                            return;
                        }
                        loadIncomingRequests();
                    }));
        });
        delete.setOnAction(event -> {
        delete.setDisable(true);
        accept.setDisable(true);

        requestService.deleteRequest(request.id()).whenComplete((deleted, error) ->
                Platform.runLater(() -> {
                    if (error != null || !Boolean.TRUE.equals(deleted)) {
                        delete.setText("Retry");
                        delete.setDisable(false);
                        accept.setDisable(false);
                        return;
                    }

                    loadIncomingRequests();
                }));
        });

        return row;
    }

    @FXML
    private void showNavigation() throws IOException {
        System.out.println("Navigation tiklandi");
        Parent mainView = FXMLLoader.load(
            getClass().getResource("/MainView.fxml")
        );

        var scene = navigationButton.getScene();
        scene.setRoot(mainView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Navigation");
    } 

     @FXML
    protected void showSchedule() throws IOException {
        Parent scheduleView = FXMLLoader.load(
            getClass().getResource("/ScheduleView.fxml")
        );

        var scene = scheduleButton.getScene();
        scene.setRoot(scheduleView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Schedule");
    }

    @FXML
    protected void showProfile() throws IOException {
        Parent profileView = FXMLLoader.load(getClass().getResource("/ProfileView.fxml"));
        var scene = navigationButton.getScene();
        scene.setRoot(profileView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Profile");
    }

    @FXML
    private void showAddFriend(ActionEvent event) throws IOException {
        var scene = ((Node) event.getSource()).getScene();

        FXMLLoader loader = new FXMLLoader(
            getClass().getResource("/AddNewFriend.fxml")
        );
        Parent addFriendView = loader.load();

        AddNewFriendController controller = loader.getController();
        controller.setFriendsView(scene.getRoot());

        scene.setRoot(addFriendView);
    }
}