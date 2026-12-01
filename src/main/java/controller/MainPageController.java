package controller;

import java.io.IOException;
import javafx.scene.control.Label;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.util.Duration;
import javafx.application.Platform;
import javafx.scene.Scene;
import service.FriendRequestService;


public class MainPageController{

    @FXML private Button navigationButton;
    @FXML private Button favoritePlacesButton;
    @FXML private Button scheduleButton;
    @FXML private Button friendsButton;

    @FXML private StackPane mapContainer;

    @FXML
    private Label friendRequestBadge;
    private Timeline notificationTimer;
    private boolean loadingRequests;
    private int notificationGeneration;

    private void updateFriendRequestBadge(int count) {
    friendRequestBadge.setText(String.valueOf(count));
    friendRequestBadge.setVisible(count > 0);
    friendRequestBadge.setManaged(count > 0);
    }   

    @FXML
    protected void showFriends() throws IOException {
        Parent friendsView = FXMLLoader.load(
            getClass().getResource("/FriendsPageView.fxml")
        );

        var scene = friendsButton.getScene();
        scene.setRoot(friendsView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Friends");
    }
    @FXML
    protected void showSchedule() throws IOException {
        System.out.println("showSchedule called");
        Parent scheduleView = FXMLLoader.load(
            getClass().getResource("/ScheduleView.fxml")
        );

        var scene = scheduleButton.getScene();
        scene.setRoot(scheduleView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Schedule");
    }

    @FXML
    protected void showNavigation() throws IOException {
        Parent mainView = FXMLLoader.load(
            getClass().getResource("/MainView.fxml")
        );

        var scene = navigationButton.getScene();
        scene.setRoot(mainView);
        ((Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Navigation");
    } 

    @FXML
    private void initialize() {
        friendsButton.sceneProperty().addListener(
            (observable, oldScene, newScene) -> {

                if (notificationTimer != null) {
                    notificationTimer.stop();
                }

                notificationGeneration++;
                loadingRequests = false;

                if (newScene != null) {
                    refreshFriendRequestBadge();

                    notificationTimer = new Timeline(
                        new KeyFrame(
                            Duration.seconds(5),
                            event -> refreshFriendRequestBadge()
                        )
                    );

                    notificationTimer.setCycleCount(
                        Timeline.INDEFINITE
                    );

                    notificationTimer.play();
                }
            }
        );
    }

    private void refreshFriendRequestBadge() {
        Scene scene = friendsButton.getScene();

        if (scene == null || loadingRequests) {
            return;
        }

        Object sessionService = scene.getProperties()
            .get(FriendRequestService.class);

        if (!(sessionService instanceof FriendRequestService requestService)) {
            return;
        }

        loadingRequests = true;
        int currentGeneration = notificationGeneration;

        requestService.listIncomingRequests()
            .whenComplete((requests, error) ->
                Platform.runLater(() -> {

                    if (currentGeneration != notificationGeneration) {
                        return;
                    }

                    loadingRequests = false;

                    if (error == null) {
                        updateFriendRequestBadge(requests.size());
                    }
                })
            );
    }
}
