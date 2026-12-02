package controller;

import javafx.fxml.FXML;
import javafx.scene.control.TextField;
import javafx.scene.control.ComboBox;
import java.time.DayOfWeek;
import java.time.LocalTime;
import model.Course;

public class AddCourseController {

    @FXML private TextField courseNameField;
    @FXML private ComboBox<DayOfWeek> dayComboBox;
    @FXML private TextField startTimeField;
    @FXML private TextField endTimeField;
    @FXML private TextField locationField;

    @FXML
    public void initialize() {
        dayComboBox.getItems().addAll(DayOfWeek.values());
    }
    

    public Course getCourse() {

        String name = courseNameField.getText().strip();
        DayOfWeek day = dayComboBox.getValue();

        LocalTime startTime =
            LocalTime.parse(startTimeField.getText().strip());

        LocalTime endTime =
            LocalTime.parse(endTimeField.getText().strip());

        String location = locationField.getText().strip();

        if (name.isBlank() || day == null
                || location.isBlank() || name.length() > 100 || location.length() > 100
                || startTime.getSecond() != 0 || startTime.getNano() != 0
                || endTime.getSecond() != 0 || endTime.getNano() != 0
                || !endTime.isAfter(startTime)) {
            throw new IllegalArgumentException();
        }

        return new Course(name, day, startTime, endTime, location);
    }
}
