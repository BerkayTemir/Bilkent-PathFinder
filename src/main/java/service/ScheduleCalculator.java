package service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import model.Course;

/** A repeating weekly timetable, using Bilkent campus time. */
public final class ScheduleCalculator {
    public static final ZoneId CAMPUS_ZONE = ZoneId.of("Europe/Istanbul");

    public record Status(boolean available, Course nextCourse,
                         LocalDateTime nextStart, long minutesRemaining) {}

    public static Status calculate(List<Course> courses, LocalDateTime now) {
        boolean available = true;
        Course next = null;
        LocalDateTime nextStart = null;
        for (Course course : courses) {
            if (course.getDay() == now.getDayOfWeek()
                    && !now.toLocalTime().isBefore(course.getStartTime())
                    && now.toLocalTime().isBefore(course.getEndTime())) {
                available = false;
            }
            int days = (course.getDay().getValue() - now.getDayOfWeek().getValue() + 7) % 7;
            LocalDateTime start = now.toLocalDate().plusDays(days).atTime(course.getStartTime());
            if (!start.isAfter(now)) {
                start = start.plusWeeks(1);
            }
            if (nextStart == null || start.isBefore(nextStart)) {
                next = course;
                nextStart = start;
            }
        }
        long minutes = nextStart == null ? 0 : (long) Math.ceil(
                Duration.between(now, nextStart).toNanos() / 60_000_000_000.0);
        return new Status(available, next, nextStart, minutes);
    }

    public static Status calculate(List<Course> courses) {
        return calculate(courses, ZonedDateTime.now(CAMPUS_ZONE).toLocalDateTime());
    }

    public static String formatRemaining(long minutes) {
        if (minutes < 60) return minutes + " min";
        long days = minutes / 1440;
        long hours = (minutes % 1440) / 60;
        long remaining = minutes % 60;
        if (days > 0) return days + " d " + hours + " h " + remaining + " min";
        return hours + " h " + remaining + " min";
    }
}
