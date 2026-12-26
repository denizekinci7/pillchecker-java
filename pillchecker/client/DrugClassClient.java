package pillchecker.client;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class DrugClassClient {

    private static final String URL =
        "https://rxnav.nlm.nih.gov/REST/rxclass/class/byDrugName.json" +
        "?relaSource=FDASPL&relas=has_epc&drugName=";
    private static final Pattern CLASS_NAME = Pattern.compile(
        "\"className\"\\s*:\\s*\"([^\"]+)\""
    );

    private static final List<String> ANTICOAGULANT = List.of(
        "anticoagulant",
        "blood thinner",
        "blood thinning",
        "blood-thinning"
    );

    /** Part of an RxClass class name -> words that drug labels use for it. */
    private static final Map<String, List<String>> LABEL_WORDS = Map.of(
        "nonsteroidal anti-inflammatory",
        List.of(
            "nsaid",
            "nonsteroidal anti-inflammatory",
            "non-steroidal anti-inflammatory"
        ),
        "vitamin k antagonist",
        ANTICOAGULANT,
        "factor xa inhibitor",
        ANTICOAGULANT,
        "thrombin inhibitor",
        ANTICOAGULANT,
        "platelet",
        List.of("antiplatelet"),
        "serotonin reuptake inhibitor",
        List.of("ssri", "serotonin reuptake inhibitor"),
        "norepinephrine reuptake inhibitor",
        List.of("snri", "norepinephrine reuptake inhibitor"),
        "monoamine oxidase inhibitor",
        List.of("maoi", "mao inhibitor", "monoamine oxidase inhibitor"),
        "angiotensin converting enzyme inhibitor",
        List.of(
            "ace inhibitor",
            "angiotensin converting enzyme",
            "angiotensin-converting enzyme"
        ),
        "benzodiazepine",
        List.of("benzodiazepine")
    );

    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .build();
    private final Map<String, Set<String>> cache = new ConcurrentHashMap<>();

    public Set<String> labelWords(String drug) {
        Set<String> known = cache.get(drug);
        if (known != null) {
            return known;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(
                URI.create(
                    URL + URLEncoder.encode(drug, StandardCharsets.UTF_8)
                )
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
            Set<String> words = wordsFor(response.body());
            cache.put(drug, words);
            return words;
        } catch (IOException e) {
            System.err.println(
                "Drug class lookup failed for " +
                    drug +
                    "; only names were checked."
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Set.of();
    }

    static Set<String> wordsFor(String json) {
        Set<String> words = new LinkedHashSet<>();
        CLASS_NAME.matcher(json)
            .results()
            .map(m -> m.group(1).toLowerCase(Locale.ROOT))
            .forEach(name ->
                LABEL_WORDS.forEach((part, labelWords) -> {
                    if (name.contains(part)) {
                        words.addAll(labelWords);
                    }
                })
            );
        return words;
    }
}
