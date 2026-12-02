package controller;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import service.AuthService;
import service.CourseService;
import service.FriendRequestService;

public class LoginController {

    @FXML
    private TextField usernameField;

    @FXML
    private PasswordField passwordField;

    @FXML
    private Label messageLabel;

    @FXML
    private void handleLogin() {

        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        if (username.isBlank() || password.isBlank()) {
            messageLabel.setText("Please fill in all fields.");
            return;
        }

        AuthService authService = new AuthService();

        try {
            if (!authService.login(username, password)) {
                messageLabel.setText("Invalid username or password!");
                return;
            }

            messageLabel.setText("Login successful!");

            Parent homePage = FXMLLoader.load(getClass().getResource("/MainView.fxml"));

            var scene = messageLabel.getScene();
            scene.getProperties().put(
                FriendRequestService.class,
                authService.createFriendRequestService()
            );
            scene.getProperties().put(AuthService.class, authService);
            scene.getProperties().put(CourseService.class, authService.createCourseService());
            scene.setRoot(homePage);
            Stage stage = (Stage) scene.getWindow();
            stage.setTitle("Bilkent Pathfinder - Navigation");
            stage.setWidth(Math.max(stage.getWidth(), 900));
            stage.setHeight(Math.max(stage.getHeight(), 650));

        } catch (Exception e) {
            authService.clearSession();
            messageLabel.setText("An error occurred! Check your connection and try again.");
            e.printStackTrace();
        }
    }

    @FXML
    private void handleForgotPassword() {

        // TODO: Open a screen that asks for the user's email.
        messageLabel.setText("Please enter your email to reset your password.");
    }
    
    @FXML
    private void handleCreateAccount() {

        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/SignUpView.fxml"));

            Parent root = loader.load();

            Stage stage = (Stage) usernameField.getScene().getWindow();

            stage.setScene(new Scene(root));
            stage.setTitle("Bilkent Pathfinder - Sign Up");

        } catch (Exception e) {
            messageLabel.setText("Could not open Sign Up.");
            e.printStackTrace();
        }
    }
    
}
