package service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;

public class AuthService {

    private static final String URL =
        "https://hcdpnqaekllmmboyhoqb.supabase.co";

    private static final String API_KEY =
        "sb_publishable_MtcqMD-ssEG-Bp13vm-3EA_F98Gr54h";

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(8)).build();

    public int testConnection() throws Exception {

        if (API_KEY == null || API_KEY.isBlank()) {
            throw new IllegalStateException(
                "SUPABASE_PUBLISHABLE_KEY is missing"
            );
        }

        HttpRequest request = HttpRequest.newBuilder().timeout(java.time.Duration.ofSeconds(15))
            .uri(URI.create(URL + "/auth/v1/health"))
            .header("apikey", API_KEY)
            .GET()
            .build();

        HttpResponse<String> response = client.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );

        return response.statusCode();
    }

    public int signUp(String email, String password, String username, String firstName, String lastName) throws Exception{

        if (API_KEY == null || API_KEY.isBlank()) {
            throw new IllegalStateException("Supabase API key is missing");
        }

        String body = """
        {
            "email": "%s",
            "password": "%s",
            "data": {
                "username": "%s",
                "first_name": "%s",
                "last_name": "%s"
            }
        }
        """.formatted(
            escapeJson(email),
            escapeJson(password),
            escapeJson(username),
            escapeJson(firstName),
            escapeJson(lastName)
        );

    HttpRequest request = HttpRequest.newBuilder().timeout(java.time.Duration.ofSeconds(15))
        .uri(URI.create(URL + "/auth/v1/signup"))
        .header("apikey", API_KEY)
        .header("Content-Type", "application/json")
        .POST(BodyPublishers.ofString(body))
        .build();

    HttpResponse<String> response = client.send(
        request,
        HttpResponse.BodyHandlers.ofString()
    );

    System.out.println("Signup status: " + response.statusCode());

    return response.statusCode();
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r")
                    .replace("\t", "\\t");
    }

    private volatile String accessToken;

    public FriendRequestService createFriendRequestService() {
        return new FriendRequestService(URI.create(URL), API_KEY, () -> accessToken);
    } 


    public CourseService createCourseService() {
        return new CourseService(URI.create(URL), API_KEY, () -> accessToken);
    }

    public void clearSession() {
        accessToken = null;
        LocalUserStorage.clearUser();
    }

    public boolean login(String username, String password) throws Exception {

        accessToken = null;
        if (API_KEY == null || API_KEY.isBlank()) {
            throw new IllegalStateException("SUPABASE_PUBLISHABLE_KEY is missing");
        }
        String body = """
            {
                "username": "%s",
                "password": "%s"
            }
            """.formatted(
                escapeJson(username),
                escapeJson(password)
            );

        HttpRequest request = HttpRequest.newBuilder().timeout(java.time.Duration.ofSeconds(15))
            .uri(URI.create(URL + "/functions/v1/username-login"))
            .header("apikey", API_KEY)
            .header("Content-Type", "application/json")
            .POST(BodyPublishers.ofString(body))
            .build();

        HttpResponse<String> response = client.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );
        System.out.println("Login status: " + response.statusCode());

        if (response.statusCode() != 200) {
            return false;
        }

        var tokenMatcher = java.util.regex.Pattern
                .compile("\"access_token\"\\s*:\\s*\"([A-Za-z0-9_.-]+)\"")
                .matcher(response.body());

        if (!tokenMatcher.find()) {
            throw new IllegalStateException("Login response is missing an access token.");
        }

        String token = tokenMatcher.group(1);
        String[] parts = token.split("\\.");
        if (parts.length != 3) throw new IllegalStateException("Invalid access token.");
        String claims = new String(java.util.Base64.getUrlDecoder().decode(parts[1]),
                java.nio.charset.StandardCharsets.UTF_8);
        String userId = com.google.gson.JsonParser.parseString(claims)
                .getAsJsonObject().get("sub").getAsString();
        LocalUserStorage.selectUser(userId);
        accessToken = token;
        return true;
    }
}
