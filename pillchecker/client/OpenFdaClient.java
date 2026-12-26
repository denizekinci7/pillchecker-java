package pillchecker.client;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import pillchecker.model.DrugLabel;

public class OpenFdaClient {

    private static final String BASE_URL =
        "https://api.fda.gov/drug/label.json";
    private static final String JSON_STRING = "\"(?:[^\"\\\\]++|\\\\.)*+\"";
    private static final String STRING_ARRAY_REGEX =
        "\"%s\"\\s*:\\s*\\[((?:\\s*+" + JSON_STRING + "\\s*+,?+)*+)\\s*+\\]";
    private static final Pattern QUOTED_STRING_PATTERN = Pattern.compile(
        JSON_STRING
    );
    private static final String[] WARNING_KEYS = {
        "warnings",
        "warnings_and_cautions",
        "do_not_use",
        "ask_doctor",
        "ask_doctor_or_pharmacist",
        "stop_use",
    };

    private static final String SALT_SUFFIX =
        "( (sodium|potassium|calcium|hydrochloride|hydrobromide|sulfate|besylate" +
        "|maleate|tartrate|bitartrate|citrate|succinate))+$";

    private final HttpClient httpClient;
    private final Duration timeout;

    public OpenFdaClient() {
        this(
            HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build(),
            Duration.ofSeconds(20)
        );
    }

    public OpenFdaClient(HttpClient httpClient, Duration timeout) {
        this.httpClient = Objects.requireNonNull(httpClient, "httpClient");
        this.timeout = Objects.requireNonNull(timeout, "timeout");
    }

    public Optional<DrugLabel> fetchByName(String drugName) {
        if (drugName == null || drugName.isBlank()) {
            return Optional.empty();
        }
        String trimmed = drugName.trim();
        String query = buildSearchQuery(trimmed);
        URI uri = URI.create(
            BASE_URL +
                "?search=" +
                URLEncoder.encode(query, StandardCharsets.UTF_8) +
                "&limit=50"
        );

        HttpRequest request = HttpRequest.newBuilder(uri)
            .timeout(timeout)
            .header("Accept", "application/json")
            .GET()
            .build();

        try {
            HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() == 404) {
                return Optional.empty();
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                System.err.println(
                    "openFDA HTTP " +
                        response.statusCode() +
                        " for query: " +
                        trimmed
                );
                return Optional.empty();
            }
            return pickLabel(
                response.body(),
                trimmed,
                Instant.now().toEpochMilli()
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.err.println("openFDA request interrupted for: " + trimmed);
            return Optional.empty();
        } catch (IOException e) {
            System.err.println(
                "openFDA request failed for " + trimmed + ": " + e.getMessage()
            );
            return Optional.empty();
        }
    }

    /**
     * Picks a label for exactly this drug, not a combination that merely contains it.
     * Among exact matches, takes the one with the most risk text.
     */
    Optional<DrugLabel> pickLabel(
        String json,
        String name,
        long fetchedTimestamp
    ) {
        String wanted = baseName(name);
        return extractResultObjects(json)
            .stream()
            .map(result ->
                parseFirstLabel(
                    "{\"results\":[" + result + "]}",
                    fetchedTimestamp
                )
            )
            .flatMap(Optional::stream)
            .filter(label ->
                Stream.concat(
                    label.getGenericNames().stream(),
                    label.getBrandNames().stream()
                ).anyMatch(candidate -> baseName(candidate).equals(wanted))
            )
            .max(
                Comparator.comparingInt(label ->
                    label.getAllRiskText().length()
                )
            );
    }

    private static String baseName(String name) {
        return name
            .trim()
            .toLowerCase(Locale.ROOT)
            .replaceFirst(SALT_SUFFIX, "");
    }

    public Optional<DrugLabel> parseFirstLabel(
        String json,
        long fetchedTimestamp
    ) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        Optional<String> firstResult = extractResultObjects(json)
            .stream()
            .findFirst();
        if (firstResult.isEmpty()) {
            return Optional.empty();
        }
        String body = firstResult.get();

        String splSetId = firstOrEmpty(extractStringArray(body, "spl_set_id"));
        List<String> brandNames = extractStringArray(body, "brand_name");
        List<String> genericNames = extractStringArray(body, "generic_name");
        List<String> rxcuis = extractStringArray(body, "rxcui");

        String warningsText = joinSections(body, WARNING_KEYS);
        String drugInteractionsText = joinSections(body, "drug_interactions");
        String contraindicationsText = joinSections(body, "contraindications");
        String boxedWarningText = joinSections(body, "boxed_warning");

        return Optional.of(
            new DrugLabel(
                splSetId,
                brandNames,
                genericNames,
                rxcuis,
                drugInteractionsText,
                warningsText,
                contraindicationsText,
                boxedWarningText,
                fetchedTimestamp
            )
        );
    }

    private static String buildSearchQuery(String name) {
        String escaped = name.toLowerCase(Locale.ROOT).replace("\"", "");
        return (
            "(openfda.brand_name:\"" +
            escaped +
            "\" OR openfda.generic_name:\"" +
            escaped +
            "\")"
        );
    }

    private static List<String> extractResultObjects(String json) {
        List<String> results = new ArrayList<>();
        int resultsIdx = json.indexOf("\"results\"");
        if (resultsIdx < 0) {
            return results;
        }
        int arrayStart = json.indexOf('[', resultsIdx);
        if (arrayStart < 0) {
            return results;
        }
        int objStart = -1;
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;

        for (int i = arrayStart + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == '{') {
                if (depth == 0) {
                    objStart = i;
                }
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0 && objStart >= 0) {
                    results.add(json.substring(objStart, i + 1));
                }
            } else if (c == ']' && depth == 0) {
                break;
            }
        }
        return results;
    }

    private static String joinSections(String json, String... keys) {
        return Stream.of(keys)
            .flatMap(key -> extractStringArray(json, key).stream())
            .collect(Collectors.joining("\n\n"));
    }

    private static List<String> extractStringArray(String json, String key) {
        Matcher keyMatcher = Pattern.compile(
            STRING_ARRAY_REGEX.formatted(Pattern.quote(key))
        ).matcher(json);
        if (!keyMatcher.find()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        Matcher itemMatcher = QUOTED_STRING_PATTERN.matcher(
            keyMatcher.group(1)
        );
        while (itemMatcher.find()) {
            values.add(unescapeJson(itemMatcher.group()));
        }
        return values
            .stream()
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
    }

    private static String unescapeJson(String quoted) {
        if (
            quoted.length() >= 2 &&
            quoted.startsWith("\"") &&
            quoted.endsWith("\"")
        ) {
            quoted = quoted.substring(1, quoted.length() - 1);
        }
        StringBuilder out = new StringBuilder(quoted.length());
        for (int i = 0; i < quoted.length(); i++) {
            char c = quoted.charAt(i);
            if (c == '\\' && i + 1 < quoted.length()) {
                char next = quoted.charAt(++i);
                switch (next) {
                    case '"', '\\', '/' -> out.append(next);
                    case 'n' -> out.append('\n');
                    case 'r' -> out.append('\r');
                    case 't' -> out.append('\t');
                    case 'u' -> {
                        if (i + 4 < quoted.length()) {
                            String hex = quoted.substring(i + 1, i + 5);
                            try {
                                out.append((char) Integer.parseInt(hex, 16));
                                i += 4;
                            } catch (NumberFormatException e) {
                                out.append("\\u").append(hex);
                            }
                        } else {
                            out.append("\\u");
                        }
                    }
                    default -> out.append('\\').append(next);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String firstOrEmpty(List<String> values) {
        return values.isEmpty() ? "" : values.getFirst();
    }
}
