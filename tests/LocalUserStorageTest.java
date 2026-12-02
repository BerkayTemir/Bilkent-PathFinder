import java.nio.file.Path;
import service.LocalUserStorage;

public class LocalUserStorageTest {
    public static void main(String[] args) {
        LocalUserStorage.clearUser();
        Path guest = LocalUserStorage.file("favorite_places.json");
        LocalUserStorage.selectUser("12345678-1234-1234-1234-123456789abc");
        Path first = LocalUserStorage.file("favorite_places.json");
        LocalUserStorage.selectUser("22345678-1234-1234-1234-123456789abc");
        Path second = LocalUserStorage.file("favorite_places.json");
        if (first.equals(second) || first.equals(guest) || second.equals(guest)) throw new AssertionError("Account paths overlap");
        LocalUserStorage.selectUser("12345678-1234-1234-1234-123456789abc");
        if (!first.equals(LocalUserStorage.file("favorite_places.json"))) throw new AssertionError("Account path not stable");
        LocalUserStorage.clearUser();
        if (!guest.equals(LocalUserStorage.file("favorite_places.json"))) throw new AssertionError("Logout did not reset path");
        System.out.println("Passed local account path isolation checks.");
    }
}
