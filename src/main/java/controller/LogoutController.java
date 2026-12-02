package controller;

import java.io.IOException;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import service.AuthService;
import service.CourseService;
import service.FriendRequestService;

public class LogoutController {
    @FXML
    private void handleLogout(ActionEvent event) throws IOException {
        Node button = (Node) event.getSource();
        Scene currentScene = button.getScene();
        Stage stage = (Stage) currentScene.getWindow();

        Parent loginView = FXMLLoader.load(getClass().getResource("/LoginView.fxml"));
        Object auth = currentScene.getProperties().remove(AuthService.class);
        if (auth instanceof AuthService authService) {
            authService.clearSession();
        }
        currentScene.getProperties().remove(CourseService.class);
        currentScene.getProperties().remove(FriendRequestService.class);
        currentScene.getProperties().remove(model.Course.class);
        currentScene.getProperties().remove(service.FavoritePlaceService.class);
        service.LocalUserStorage.clearUser();
        currentScene.setRoot(loginView);
        stage.setTitle("Bilkent Pathfinder - Login");
        
    }
}
