package pillchecker.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Local brand names from pillchecker/brands.csv, matched exactly and only in their own region. */
final class BrandList {

    static String toIngredient(String name) {
        String region = System.getProperty("pill.region", Locale.getDefault().getCountry());
        String key = name.trim().replace('İ', 'I').toLowerCase(Locale.ROOT);
        try (InputStream in = BrandList.class.getResourceAsStream("/pillchecker/brands.csv")) {
            if (in == null) {
                System.err.println("brands.csv not found; local brands were not checked.");
                return name;
            }
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                String[] cell = line.split(",", 4);
                if (cell.length >= 3 && cell[0].equalsIgnoreCase(region) && cell[1].equals(key)) {
                    System.out.println("Using \"" + cell[2] + "\" for \"" + name + "\" (" + region + " brand).");
                    return cell[2];
                }
            }
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
