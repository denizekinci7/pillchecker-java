package pillchecker.cache;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import pillchecker.model.DrugLabel;

public class LocalCache {

    private final Path cacheDir;
    private final Duration ttl;
    private final ConcurrentHashMap<String, CacheEntry> memory =
        new ConcurrentHashMap<>();

    public LocalCache(Path cacheDir, Duration ttl) {
        this.cacheDir = Objects.requireNonNull(cacheDir, "cacheDir");
        this.ttl = Objects.requireNonNull(ttl, "ttl");
    }

    public Optional<DrugLabel> getIfValid(String drugName) {
        String key = normalizeKey(drugName);
        if (key.isEmpty()) {
            return Optional.empty();
        }

        CacheEntry entry = memory.get(key);
        if (entry == null) {
            entry = readFromDisk(key).orElse(null);
            if (entry == null) {
                return Optional.empty();
            }
            memory.put(key, entry);
        }

        if (isExpired(entry) || isIncomplete(entry.label())) {
            invalidate(key);
            return Optional.empty();
        }

        return Optional.of(entry.label());
    }

    public void put(String drugName, DrugLabel label) {
        String key = normalizeKey(drugName);
        if (key.isEmpty() || label == null) {
            return;
        }
        if (isIncomplete(label)) {
            return;
        }

        CacheEntry entry = new CacheEntry(label, Instant.now().toEpochMilli());
        memory.put(key, entry);
        writeToDisk(key, entry);
    }

    public void invalidate(String drugName) {
        String key = normalizeKey(drugName);
        if (key.isEmpty()) {
            return;
        }
        memory.remove(key);
        try {
            Files.deleteIfExists(fileForKey(key));
        } catch (IOException ignored) {}
    }

    public void clear() {
        memory.clear();
        if (!Files.isDirectory(cacheDir)) {
            return;
        }
        try (var stream = Files.list(cacheDir)) {
            stream
                .filter(p -> p.toString().endsWith(".bin"))
                .forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {}
                });
        } catch (IOException ignored) {}
    }

    private boolean isExpired(CacheEntry entry) {
        long ageMs = Instant.now().toEpochMilli() - entry.cachedAtEpochMs();
        return ageMs > ttl.toMillis();
    }

    private boolean isIncomplete(DrugLabel label) {
        return label.getAllRiskText().isBlank();
    }

    private Path fileForKey(String key) {
        String safe =
            Integer.toHexString(key.hashCode()) +
            "_" +
            key.replaceAll("[^a-z0-9_-]", "_");
        return cacheDir.resolve(safe + ".bin");
    }

    private Optional<CacheEntry> readFromDisk(String key) {
        Path file = fileForKey(key);
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try (
            ObjectInputStream in = new ObjectInputStream(
                Files.newInputStream(file)
            )
        ) {
            Object obj = in.readObject();
            if (obj instanceof CacheEntry entry) {
                return Optional.of(entry);
            }
        } catch (IOException | ClassNotFoundException ignored) {}
        return Optional.empty();
    }

    private void writeToDisk(String key, CacheEntry entry) {
        Path target = fileForKey(key);
        Path temp = cacheDir.resolve(target.getFileName().toString() + ".tmp");
        try {
            Files.createDirectories(cacheDir);
            try (
                ObjectOutputStream out = new ObjectOutputStream(
                    Files.newOutputStream(temp)
                )
            ) {
                out.writeObject(entry);
            }
            try {
                Files.move(
                    temp,
                    target,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                );
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ignored) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignoredToo) {}
        }
    }

    private static String normalizeKey(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private record CacheEntry(
        DrugLabel label,
        long cachedAtEpochMs
    ) implements java.io.Serializable {}
}
