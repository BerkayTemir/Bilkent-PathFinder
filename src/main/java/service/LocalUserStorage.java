package service;

import java.nio.file.Path;
import java.util.UUID;

/** Local preferences only; course records still live in Supabase. */
public final class LocalUserStorage {
    private static final Path BASE = Path.of(System.getProperty("user.home"), ".bilkent-pathfinder");
    private static Path folder = BASE.resolve("guest");

    private LocalUserStorage() {}

    public static void selectUser(String userId) {
        folder = BASE.resolve(UUID.fromString(userId).toString());
    }

    public static void clearUser() {
        folder = BASE.resolve("guest");
    }

    public static Path file(String name) {
        return folder.resolve(name);
    }
}
