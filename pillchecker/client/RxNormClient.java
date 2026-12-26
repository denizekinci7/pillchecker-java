package pillchecker.client;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

public class RxNormClient {

    private static final String BASE_URL = "https://rxnav.nlm.nih.gov/REST/";
    private static final Pattern ID = Pattern.compile(
        "\"rxnormId\"\\s*:\\s*\\[\\s*\"(\\d+)\""
    );
    private static final Pattern NAME = Pattern.compile(
        "\"name\"\\s*:\\s*\"([^\"]+)\""
    );
    private static final Pattern SUGGESTIONS = Pattern.compile(
        "\"suggestion\"\\s*:\\s*\\[([^\\]]*)\\]"
    );

    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();

    /** Returns the single ingredient for a name, or the name as typed. */
    public String toIngredient(String name) {
        name = DrugAliases.toUsName(BrandList.toIngredient(name));
        try {
            String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8);
            var id = ID.matcher(get("rxcui.json?search=2&name=" + encoded));
            if (!id.find()) {
                suggest(name, encoded);
                return name;
            }
            List<String> ingredients = NAME.matcher(
                get("rxcui/" + id.group(1) + "/related.json?tty=IN")
            )
                .results()
                .map(m -> m.group(1))
                .distinct()
                .toList();
            if (ingredients.size() != 1) {
                return name;
            }
            String ingredient = ingredients.get(0);
            if (!ingredient.equalsIgnoreCase(name)) {
                System.out.println(
                    "Using \"" + ingredient + "\" for \"" + name + "\"."
                );
            }
            return ingredient;
        } catch (IOException e) {
            System.err.println(
                "RxNorm lookup failed for " + name + "; using it as typed."
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return name;
    }

    private void suggest(String name, String encoded)
        throws IOException, InterruptedException
    {
        var match = SUGGESTIONS.matcher(
            get("spellingsuggestions.json?name=" + encoded)
        );
        String hint =
            match.find() && !match.group(1).isBlank()
                ? " Did you mean: " + match.group(1).replace("\"", "") + "?"
                : " It may be a brand not sold in the US; try the active ingredient.";
        System.out.println("\"" + name + "\" not recognized." + hint);
    }

    private String get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(
            URI.create(BASE_URL + path)
        )
            .timeout(Duration.ofSeconds(20))
            .build();
        HttpResponse<String> response = http.send(
            request,
            HttpResponse.BodyHandlers.ofString()
        );
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode());
        }
        return response.body();
    }
}
