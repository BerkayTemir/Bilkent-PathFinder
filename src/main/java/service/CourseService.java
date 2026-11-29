package service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import model.Course;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/** All writes use the signed-in user's JWT; ownership is enforced by Supabase. */
public final class CourseService {
    private final URI baseUrl;
    private final String apiKey;
    private final Supplier<String> accessToken;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8)).build();
    private static final String TABLE = "/rest/v1/pathfinder_courses";

    public record FriendStatus(String username, Boolean available, Long minutesUntilNext, String note) {}

    public CourseService(URI baseUrl, String apiKey, Supplier<String> accessToken) {
        this.baseUrl = baseUrl;
        this.apiKey = apiKey;
        this.accessToken = accessToken;
    }

    public CompletableFuture<List<Course>> loadCourses() {
        return request("GET", TABLE + "?select=id,name,day_of_week,start_time,end_time,location"
                + "&order=day_of_week,start_time,id", null).thenApply(body -> {
            List<Course> courses = new ArrayList<>();
            for (var element : array(body)) courses.add(readCourse(element.getAsJsonObject()));
            return courses;
        });
    }

    public CompletableFuture<Course> addCourse(Course course) {
        JsonObject body = new JsonObject();
        body.addProperty("name", course.getName());
        body.addProperty("day_of_week", course.getDay().getValue());
        body.addProperty("start_time", course.getStartTime().toString());
        body.addProperty("end_time", course.getEndTime().toString());
        body.addProperty("location", course.getLocation());
        return request("POST", TABLE, body.toString()).thenApply(result -> {
            JsonArray rows = array(result);
            if (rows.size() != 1) throw new IllegalStateException("Course was not saved.");
            return readCourse(rows.get(0).getAsJsonObject());
        });
    }

    public CompletableFuture<Void> removeCourse(Course course) {
        if (course.getId() <= 0) return CompletableFuture.failedFuture(
                new IllegalArgumentException("Invalid course ID."));
        return request("DELETE", TABLE + "?id=eq." + course.getId(), null).thenApply(result -> {
            if (array(result).size() != 1) throw new IllegalStateException("Course no longer exists. Refresh.");
            return null;
        });
    }

    public CompletableFuture<List<FriendStatus>> listFriendStatuses() {
        return request("POST", "/rest/v1/rpc/pathfinder_friend_statuses", "{}").thenApply(body -> {
            List<FriendStatus> statuses = new ArrayList<>();
            for (var item : array(body)) {
                JsonObject row = item.getAsJsonObject();
                Boolean available = row.get("available").isJsonNull() ? null : row.get("available").getAsBoolean();
                Long minutes = row.get("minutes_until_next").isJsonNull() ? null : row.get("minutes_until_next").getAsLong();
                statuses.add(new FriendStatus(row.get("username").getAsString(), available, minutes, row.get("note").getAsString()));
            }
            return statuses;
        });
    }

    private static JsonArray array(String body) {
        return JsonParser.parseString(body).getAsJsonArray();
    }

    private static Course readCourse(JsonObject row) {
        return new Course(row.get("id").getAsLong(), row.get("name").getAsString(),
                DayOfWeek.of(row.get("day_of_week").getAsInt()),
                LocalTime.parse(row.get("start_time").getAsString()),
                LocalTime.parse(row.get("end_time").getAsString()), row.get("location").getAsString());
    }

    private CompletableFuture<String> request(String method, String path, String body) {
        String token = accessToken.get();
        if (token == null || token.isBlank() || apiKey == null || apiKey.isBlank()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Sign in again."));
        }
        HttpRequest request = HttpRequest.newBuilder(baseUrl.resolve(path))
                .timeout(Duration.ofSeconds(15))
                .header("apikey", apiKey)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Prefer", "return=representation")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body)).build();
        return http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenApply(response -> {
            int status = response.statusCode();
            if (status == 401 || status == 403) throw new IllegalStateException(
                    "Access denied. Sign in again or check Supabase permissions (HTTP " + status + ").");
            if (status < 200 || status >= 300) {
                String detail = "Supabase HTTP " + status + ".";
                try {
                    JsonObject error = JsonParser.parseString(response.body()).getAsJsonObject();
                    if (error.has("code")) detail += " Code: " + error.get("code").getAsString();
                } catch (RuntimeException ignored) { }
                throw new IllegalStateException(detail + " Check setup or refresh.");
            }
            return response.body();
        });
    }
}
