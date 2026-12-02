package controller;

import java.io.IOException;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** Shared navigation, independent of any page-specific FXML fields. */
public abstract class PageController {
    protected final void openPage(Node source, String resource, String title) throws IOException {
        Scene scene = source.getScene();
        if (scene == null) return;
        if (!resource.equals("/MainView.fxml")) {
            scene.getProperties().remove(model.Course.class);
            scene.getProperties().remove(service.FavoritePlaceService.class);
        }
        Parent view = FXMLLoader.load(getClass().getResource(resource));
        scene.setRoot(view);
        if (scene.getWindow() instanceof Stage stage) {
            stage.setTitle("Bilkent Pathfinder - " + title);
        }
    }

    @FXML protected void showNavigation(ActionEvent event) throws IOException {
        openPage((Node) event.getSource(), "/MainView.fxml", "Navigation");
    }
    @FXML protected void showFavoritePlaces(ActionEvent event) throws IOException {
        openPage((Node) event.getSource(), "/FavoritePlacesView.fxml", "Favorite Places");
    }
    @FXML protected void showSchedule(ActionEvent event) throws IOException {
        openPage((Node) event.getSource(), "/ScheduleView.fxml", "Schedule");
    }
    @FXML protected void showFriends(ActionEvent event) throws IOException {
        openPage((Node) event.getSource(), "/FriendsPageView.fxml", "Friends");
    }
    @FXML protected void showProfile(ActionEvent event) throws IOException {
        openPage((Node) event.getSource(), "/ProfileView.fxml", "Profile");
    }
}
