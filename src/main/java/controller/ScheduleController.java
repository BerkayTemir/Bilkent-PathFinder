package controller;

import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Comparator;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.paint.Color;
import javafx.util.Duration;
import model.Course;
import service.CourseService;
import service.ScheduleCalculator;

public class ScheduleController extends MainPageController {
    // No static list: every new page loads only the signed-in account's courses.
    private final ObservableList<Course> courses = FXCollections.observableArrayList();
    private CourseService service;
    private boolean loaded;
    private boolean busy;
    private boolean dialogOpen;
    private Timeline clock;
    private int elapsed;
    private int generation;

    @FXML private Label statusLabel;
    @FXML private Label nextClassLabel;
    @FXML private Label remainingTimeLabel;
    @FXML private Label syncLabel;
    @FXML private ListView<Course> courseListView;
    @FXML private Button addCourseButton;
    @FXML private Button removeCourseButton;
    @FXML private Button refreshButton;

    @FXML
    public void initialize() {
        courseListView.setItems(courses);
        updateButtons();
        courseListView.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> updateButtons());
        courseListView.sceneProperty().addListener((obs, oldScene, newScene) -> {
            if (clock != null) clock.stop();
            generation++;
            service = null;
            loaded = false;
            busy = false;
            courses.clear();
            updateStatus();
            if (newScene != null) start(newScene);
        });
    }

    private void start(Scene scene) {
        if (!(scene.getProperties().get(CourseService.class) instanceof CourseService sessionService)) {
            syncLabel.setText("Sign in to load your schedule.");
            updateButtons();
            return;
        }
        service = sessionService;
        refreshCourses();
        elapsed = 0;
        clock = new Timeline(new KeyFrame(Duration.seconds(1), event -> {
            updateStatus();
            if (++elapsed >= 60) {
                elapsed = 0;
                if (!busy && !dialogOpen) refreshCourses();
            }
        }));
        clock.setCycleCount(Timeline.INDEFINITE);
        clock.play();
    }

    @FXML
    private void refreshCourses() {
        if (service == null || busy) return;
        int requestGeneration = generation;
        Course previouslySelected = courseListView.getSelectionModel().getSelectedItem();
        setBusy(true, "Loading schedule...");
        service.loadCourses().whenComplete((result, error) -> Platform.runLater(() -> {
            if (requestGeneration != generation) return;
            if (error != null) {
                loaded = false;
                courses.clear();
                setBusy(false, errorText(error));
            } else {
                courses.setAll(result);
                if (previouslySelected != null) {
                    for (Course course : courses) {
                        if (course.getId() == previouslySelected.getId()) {
                            courseListView.getSelectionModel().select(course);
                            break;
                        }
                    }
                }
                loaded = true;
                setBusy(false, "Saved to Supabase");
            }
            updateStatus();
        }));
    }

    @FXML
    private void addCourse() throws IOException {
        if (!loaded || busy || service == null) return;
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/AddCourseView.fxml"));
        Parent content = loader.load();
        AddCourseController controller = loader.getController();
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(addCourseButton.getScene().getWindow());
        dialog.setTitle("Add Course");
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        // Keep the dialog open when validation fails.
        Button ok = (Button) dialog.getDialogPane().lookupButton(ButtonType.OK);
        final Course[] validated = new Course[1];
        ok.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            try {
                validated[0] = controller.getCourse();
            } catch (DateTimeParseException | IllegalArgumentException e) {
                event.consume();
                Alert alert = new Alert(Alert.AlertType.ERROR,
                        "Enter a name, day, location and valid HH:mm times. End must be after start.");
                alert.initOwner(dialog.getDialogPane().getScene().getWindow());
                alert.showAndWait();
            }
        });
        dialogOpen = true;
        ButtonType choice;
        try {
            choice = dialog.showAndWait().orElse(ButtonType.CANCEL);
        } finally {
            dialogOpen = false;
        }
        if (choice != ButtonType.OK || validated[0] == null) return;
        if (service == null || !loaded || busy) return;
        int requestGeneration = generation;
        setBusy(true, "Saving course...");
        service.addCourse(validated[0]).whenComplete((saved, error) -> Platform.runLater(() -> {
            if (requestGeneration != generation) return;
            if (error != null) {
                loaded = false;
                setBusy(false, errorText(error) + " Refresh before retrying.");
            } else {
                courses.add(saved);
                courses.sort(Comparator.comparing(Course::getDay).thenComparing(Course::getStartTime));
                setBusy(false, "Saved to Supabase");
            }
            updateStatus();
        }));
    }

    @FXML
    private void showNavigation(javafx.event.ActionEvent event) throws java.io.IOException {
        javafx.scene.Parent mainView = javafx.fxml.FXMLLoader.load(getClass().getResource("/MainView.fxml"));
        javafx.scene.Scene scene = ((javafx.scene.Node) event.getSource()).getScene();
        scene.setRoot(mainView);
        ((javafx.stage.Stage) scene.getWindow()).setTitle("Bilkent Pathfinder - Navigation");
    }

    @FXML
    private void removeCourse() {
        Course selected = courseListView.getSelectionModel().getSelectedItem();
        if (selected == null || service == null || !loaded || busy) return;
        int requestGeneration = generation;
        setBusy(true, "Removing course...");
        service.removeCourse(selected).whenComplete((ignored, error) -> Platform.runLater(() -> {
            if (requestGeneration != generation) return;
            if (error != null) {
                loaded = false;
                setBusy(false, errorText(error) + " Refresh before retrying.");
            } else {
                courses.remove(selected);
                setBusy(false, "Saved to Supabase");
            }
            updateStatus();
        }));
    }

    private void updateStatus() {
        if (!loaded) {
            statusLabel.setText("Unknown");
            statusLabel.setTextFill(Color.SLATEGRAY);
            nextClassLabel.setText("Schedule not loaded");
            remainingTimeLabel.setText("-");
            return;
        }
        var status = ScheduleCalculator.calculate(courses);
        statusLabel.setText(status.available() ? "Available" : "Unavailable");
        statusLabel.setTextFill(status.available() ? Color.FORESTGREEN : Color.FIREBRICK);
        if (status.nextCourse() == null) {
            nextClassLabel.setText("No upcoming class");
            remainingTimeLabel.setText("-");
        } else {
            Course course = status.nextCourse();
            nextClassLabel.setText(course.getName() + " | " + status.nextStart().format(
                    DateTimeFormatter.ofPattern("EEE dd MMM, HH:mm", java.util.Locale.ENGLISH))
                    + " | " + course.getLocation());
            remainingTimeLabel.setText(ScheduleCalculator.formatRemaining(status.minutesRemaining()) + " left");
        }
    }

    private void setBusy(boolean value, String message) {
        busy = value;
        syncLabel.setText(message);
        updateButtons();
    }

    private void updateButtons() {
        addCourseButton.setDisable(busy || !loaded);
        removeCourseButton.setDisable(busy || !loaded || courseListView.getSelectionModel().getSelectedItem() == null);
        refreshButton.setDisable(busy || service == null);
    }

    private String errorText(Throwable error) {
        while (error.getCause() != null && error instanceof java.util.concurrent.CompletionException) error = error.getCause();
        if (error instanceof IllegalStateException) return error.getMessage();
        return "Connection error. Check your internet and refresh.";
    }
}
