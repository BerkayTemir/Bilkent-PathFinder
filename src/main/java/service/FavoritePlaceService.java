package service;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import map.Location;
import model.FavoritePlace;

public class FavoritePlaceService {

    private final Path storagePath = LocalUserStorage.file("favorite_places.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public List<FavoritePlace> getAllFavorites() {
        try {
            return readFavorites();
        } catch (IOException e) {
            System.err.println("Could not read local favorites: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    private List<FavoritePlace> readFavorites() throws IOException {
        if (!Files.exists(storagePath)) {
            return new ArrayList<>();
        }
        try {
            String json = Files.readString(storagePath);
            Type listType = new TypeToken<ArrayList<FavoritePlace>>() {}.getType();
            List<FavoritePlace> loaded = GSON.fromJson(json, listType);
            return (loaded != null) ? loaded : new ArrayList<>();
        } catch (com.google.gson.JsonParseException e) {
            throw new IOException("Invalid favorites file", e);
        }
    }

    public boolean isFavorite(long locationId) {
        return getAllFavorites().stream().anyMatch(f -> f.getLocationId() == locationId);
    }

    public void addFavorite(Location location, String customNote) throws IOException {
        if (location == null) {
            return;
        }
        List<FavoritePlace> list = readFavorites();
        list.removeIf(f -> f.getLocationId() == location.getId());

        String note = (customNote == null) ? "" : customNote.trim();
        list.add(new FavoritePlace(
                location.getId(),
                location.getName(),
                note,
                location.getType().name(),
                location.getLat(),
                location.getLon()
        ));
        saveAll(list);
    }

    public void removeFavorite(long locationId) throws IOException {
        List<FavoritePlace> list = readFavorites();
        if (list.removeIf(f -> f.getLocationId() == locationId)) {
            saveAll(list);
        }
    }

    private void saveAll(List<FavoritePlace> list) throws IOException {
        Files.createDirectories(storagePath.getParent());
        Files.writeString(storagePath, GSON.toJson(list));
    }

}