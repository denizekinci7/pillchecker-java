package pillchecker.cache;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The user's saved medications, one name per line. */
public class MedicationList {

    private final Path file;

    public MedicationList() {
        this(
            Path.of(
                System.getProperty("user.home"),
                ".pillchecker",
                "medications.txt"
            )
        );
    }

    public MedicationList(Path file) {
        this.file = file;
    }

    public List<String> all() {
        if (Files.notExists(file)) {
            return List.of();
        }
        try {
            return Files.readAllLines(file)
                .stream()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        } catch (IOException e) {
            // Never treat an unreadable list as an empty one
            throw new UncheckedIOException("Cannot read " + file, e);
        }
    }

    public void add(String drug) {
        String name = normalize(drug);
        List<String> names = new ArrayList<>(all());
        if (!name.isEmpty() && !names.contains(name)) {
            names.add(name);
            save(names);
        }
    }

    public void remove(String drug) {
        List<String> names = new ArrayList<>(all());
        if (names.remove(normalize(drug))) {
            save(names);
        } else {
            System.out.println("\"" + drug + "\" is not in your list.");
        }
    }

    public void print() {
        List<String> names = all();
        System.out.println(
            names.isEmpty()
                ? "Your medication list is empty."
                : "Your medications: " + String.join(", ", names)
        );
    }

    private void save(List<String> names) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.write(file, names);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save " + file, e);
        }
    }

    private static String normalize(String drug) {
        return drug.trim().toLowerCase(Locale.ROOT);
    }
}
