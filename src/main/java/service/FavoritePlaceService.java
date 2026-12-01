package service;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import map.Location;
import model.FavoritePlace;

public class FavoritePlaceService {

    private static final Path STORAGE_PATH = Paths.get("favorite_places.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Long pendingTargetLocationId = null;

    public List<FavoritePlace> getAllFavorites() {
        if (!Files.exists(STORAGE_PATH)) {
            return new ArrayList<>();
        }
        try {
            String json = Files.readString(STORAGE_PATH);
            Type listType = new TypeToken<ArrayList<FavoritePlace>>() {}.getType();
            List<FavoritePlace> loaded = GSON.fromJson(json, listType);
            return (loaded != null) ? loaded : new ArrayList<>();
        } catch (IOException e) {
            System.out.println("Could not read favorite_places.json: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    public boolean isFavorite(long locationId) {
        return getAllFavorites().stream().anyMatch(f -> f.getLocationId() == locationId);
    }

    public void addFavorite(Location location, String customNote) {
        if (location == null) {
            return;
        }
        List<FavoritePlace> list = getAllFavorites();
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

    public void removeFavorite(long locationId) {
        List<FavoritePlace> list = getAllFavorites();
        if (list.removeIf(f -> f.getLocationId() == locationId)) {
            saveAll(list);
        }
    }

    private void saveAll(List<FavoritePlace> list) {
        try {
            Files.writeString(STORAGE_PATH, GSON.toJson(list));
        } catch (IOException e) {
            System.out.println("Could not save favorite_places.json: " + e.getMessage());
        }
    }

    public static void setPendingTargetLocationId(Long locationId) {
        pendingTargetLocationId = locationId;
    }

    public static Long consumePendingTargetLocationId() {
        Long id = pendingTargetLocationId;
        pendingTargetLocationId = null;
        return id;
    }
}