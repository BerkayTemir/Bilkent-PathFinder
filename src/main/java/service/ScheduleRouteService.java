package service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import map.CampusGraph;
import map.Location;
import map.LocationType;
import model.Course;

public class ScheduleRouteService {

    private static Course pendingCourse = null;

    private static final Map<String, List<String>> BUILDING_KEYWORDS = Map.ofEntries(
            Map.entry("EE", List.of("ee", "elektrik", "electrical")),
            Map.entry("EA", List.of("ea", "mühendislik", "engineering")),
            Map.entry("EB", List.of("eb")),
            Map.entry("MA", List.of("ma", "işletme", "management")),
            Map.entry("SA", List.of("sa", "fen", "science")),
            Map.entry("SB", List.of("sb", "fen", "science")),
            Map.entry("FF", List.of("ff", "güzel sanatlar", "art")),
            Map.entry("FA", List.of("fa", "güzel sanatlar")),
            Map.entry("FB", List.of("fb", "güzel sanatlar")),
            Map.entry("FC", List.of("fc", "güzel sanatlar")),
            Map.entry("B", List.of("b binası", "b building", "hukuk", "law")),
            Map.entry("A", List.of("a binası", "a building", "iktisadi", "economics")),
            Map.entry("G", List.of("g binası", "g building", "eğitim", "education")),
            Map.entry("V", List.of("v binası", "v building")),
            Map.entry("T", List.of("t binası", "t building")),
            Map.entry("H", List.of("h binası", "h building")),
            Map.entry("L", List.of("l binası", "l building")),
            Map.entry("M", List.of("m binası", "m building")),
            Map.entry("N", List.of("n binası", "n building")),
            Map.entry("P", List.of("p binası", "p building")),
            Map.entry("R", List.of("r binası", "r building")),
            Map.entry("S", List.of("s binası", "s building")),
            Map.entry("U", List.of("u binası", "u building")),
            Map.entry("LIB", List.of("kütüphane", "library"))
    );

    public static void setPendingCourse(Course course) {
        pendingCourse = course;
    }

    public static Course consumePendingCourse() {
        Course course = pendingCourse;
        pendingCourse = null;
        return course;
    }

    public static Location resolveBuildingLocation(CampusGraph graph, String rawClassroom) {
        if (graph == null || rawClassroom == null || rawClassroom.isBlank()) {
            return null;
        }

        Locale tr = Locale.forLanguageTag("tr-TR");
        String query = rawClassroom.trim().toLowerCase(tr);
        String code = extractBuildingCode(rawClassroom);
        String upperCode = (code != null) ? code.toUpperCase(Locale.ENGLISH) : null;
        String lowerCode = (code != null) ? code.toLowerCase(tr) : null;
        Pattern tokenPattern = (lowerCode != null)
                ? Pattern.compile("(^|[^a-zçğıöşü0-9])" + Pattern.quote(lowerCode) + "([^a-zçğıöşü0-9]|$)")
                : null;
        List<String> keywords = (upperCode != null) ? BUILDING_KEYWORDS.get(upperCode) : null;

        Location bestMatch = null;
        int bestScore = Integer.MIN_VALUE;

        for (Location loc : graph.getNamedPOIs()) {
            String name = loc.getName().toLowerCase(tr).trim();
            int matchScore = 0;

            // 1. Tam isim eşleşmesi (ör. "EE Binası" veya "Main Library")
            if (name.equals(query)) {
                matchScore += 120;
            } else if (query.length() >= 4 && name.contains(query)) {
                matchScore += 80;
            }

            // 2. Bina kodu eşleşmesi (ör. "EE-01" -> "EE Binası", "B-204" -> "B Binası")
            if (tokenPattern != null && tokenPattern.matcher(name).find()) {
                matchScore += 70;
                if (name.equals(lowerCode)
                        || name.equals(lowerCode + " binası")
                        || name.equals(lowerCode + " building")
                        || name.equals("building " + lowerCode)) {
                    matchScore += 50;
                }
            }

            // 3. Bilkent fakülte / bina anahtar kelimesi eşleşmesi
            if (keywords != null) {
                for (String kw : keywords) {
                    if (name.contains(kw)) {
                        matchScore += 60;
                        break;
                    }
                }
            }

            if (matchScore == 0) {
                continue;
            }

            // 4. Akademik bina ve kütüphanelere öncelik ver; durak, kafe, SİA ve yurtları ele
            if (loc.getType() == LocationType.ACADEMIC_BUILDING || loc.getType() == LocationType.LIBRARY) {
                matchScore += 100;
            } else if (loc.getType() == LocationType.OTHER) {
                matchScore += 30;
            } else {
                matchScore -= 100;
            }

            if (name.contains("sia") || name.contains("sigara") || name.contains("smoking")
                    || name.contains("durak") || name.contains("durağı") || name.contains("stop")
                    || name.contains("cafe") || name.contains("kafe")
                    || name.contains("yurt") || name.contains("dorm")) {
                matchScore -= 90;
            }

            if (matchScore > bestScore) {
                bestScore = matchScore;
                bestMatch = loc;
            }
        }

        return (bestScore > 0) ? bestMatch : null;
    }

    private static String extractBuildingCode(String classroom) {
        String cleaned = classroom.trim().toUpperCase(Locale.ENGLISH)
                .replaceAll("\\s+(BINASI|BİNASI|BUILDING|BLOK|BLOCK)$", "")
                .trim();

        Matcher m = Pattern.compile("^([A-Z]{1,3})(?:\\s*[-/\\s]\\s*[A-Z0-9]+|\\d+.*)$").matcher(cleaned);
        if (m.find()) {
            return m.group(1);
        }
        if (cleaned.matches("^[A-Z]{1,3}$")) {
            return cleaned;
        }
        return null;
    }
}