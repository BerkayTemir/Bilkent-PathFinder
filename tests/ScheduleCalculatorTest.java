import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import model.Course;
import service.ScheduleCalculator;

/** Runs without JavaFX, Gson, Maven or Supabase. */
public class ScheduleCalculatorTest {
    private static int checks;
    private static Course course(String name, DayOfWeek day, String start, String end) {
        return new Course(name, day, LocalTime.parse(start), LocalTime.parse(end), "EA409");
    }
    private static ScheduleCalculator.Status at(List<Course> courses, String now) {
        return ScheduleCalculator.calculate(courses, LocalDateTime.parse(now));
    }
    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        checks++;
    }
    public static void main(String[] args) {
        var monday = course("CS102", DayOfWeek.MONDAY, "14:30", "15:20");
        var later = course("MATH102", DayOfWeek.MONDAY, "16:00", "16:50");
        var tuesday = course("PHYS101", DayOfWeek.TUESDAY, "08:40", "09:30");
        var courses = List.of(tuesday, later, monday);
        var before = at(courses, "2026-11-30T14:00:00");
        check(before.available(), "Before class available");
        check(before.nextCourse() == monday && before.minutesRemaining() == 30, "Earliest upcoming class");
        check(!at(courses, "2026-11-30T14:30:00").available(), "Start inclusive");
        var during = at(courses, "2026-11-30T14:45:00");
        check(!during.available() && during.nextCourse() == later && during.minutesRemaining() == 75, "During class, next not current");
        check(at(courses, "2026-11-30T15:20:00").available(), "End exclusive");
        check(at(courses, "2026-11-30T18:00:00").nextCourse() == tuesday, "Next day");
        var nextWeek = at(List.of(monday), "2026-11-30T16:00:00");
        check(nextWeek.nextStart().equals(LocalDateTime.parse("2026-12-07T14:30:00")), "Same day next week");
        var sunday = at(courses, "2026-12-06T23:59:00");
        check(sunday.nextCourse() == monday && sunday.minutesRemaining() == 871, "Sunday to Monday");
        var empty = at(List.of(), "2026-11-30T14:30:00");
        check(empty.available() && empty.nextCourse() == null, "Empty schedule");
        var overlap = course("ENG102", DayOfWeek.MONDAY, "15:00", "15:50");
        check(!at(List.of(monday, overlap), "2026-11-30T15:21:00").available(), "Overlapping courses");
        check(at(courses, "2026-11-30T14:29:59").minutesRemaining() == 1, "Round up remaining minute");
        check(ScheduleCalculator.formatRemaining(90).equals("1 h 30 min"), "Format hours");
        check(ScheduleCalculator.formatRemaining(1501).equals("1 d 1 h 1 min"), "Format days");
        check(ScheduleCalculator.CAMPUS_ZONE.getId().equals("Europe/Istanbul"), "Campus timezone");
        System.out.println("Passed " + checks + " schedule checks.");
    }
}
