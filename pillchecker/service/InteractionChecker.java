package pillchecker.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import pillchecker.cache.LocalCache;
import pillchecker.client.DrugClassClient;
import pillchecker.client.OpenFdaClient;
import pillchecker.model.DrugLabel;
import pillchecker.model.InteractionAlert;
import pillchecker.model.Severity;

public class InteractionChecker {

    private static final String SOURCE = "openFDA label text + LocalCache";
    private static final String SALT_SUFFIX =
        "( (sodium|potassium|calcium|hydrochloride|hydrobromide|sulfate|besylate" +
        "|maleate|tartrate|bitartrate|citrate|succinate))+$";
    private final LocalCache cache;
    private final OpenFdaClient client;
    private final DrugClassClient classes = new DrugClassClient();

    public InteractionChecker(LocalCache cache, OpenFdaClient client) {
        this.cache = Objects.requireNonNull(cache, "cache");
        this.client = Objects.requireNonNull(client, "client");
    }

    public Optional<DrugLabel> resolveLabel(String drugName) {
        if (drugName == null || drugName.isBlank()) {
            return Optional.empty();
        }
        String trimmed = drugName.trim();

        Optional<DrugLabel> cached = cache.getIfValid(trimmed);
        if (cached.isPresent()) {
            return cached;
        }

        Optional<DrugLabel> fetched = client.fetchByName(trimmed);
        fetched.ifPresent(label -> cache.put(trimmed, label));
        return fetched;
    }

    public InteractionAlert checkPair(String drugA, String drugB) {
        return KnownPairs.apply(checkLabels(drugA, drugB));
    }

    private InteractionAlert checkLabels(String drugA, String drugB) {
        String nameA = normalize(drugA);
        String nameB = normalize(drugB);

        if (nameA.isEmpty() || nameB.isEmpty()) {
            return InteractionAlert.unresolved(
                nameA,
                nameB,
                "Both drug names are required to check an interaction."
            );
        }

        Optional<DrugLabel> labelA = resolveLabel(nameA);
        Optional<DrugLabel> labelB = resolveLabel(nameB);

        if (labelA.isEmpty() || labelB.isEmpty()) {
            String missing =
                labelA.isEmpty() && labelB.isEmpty()
                    ? nameA + " and " + nameB
                    : labelA.isEmpty()
                      ? nameA
                      : nameB;
            return InteractionAlert.unresolved(
                nameA,
                nameB,
                "No label could be loaded for: " +
                    missing +
                    ". Check the spelling and your connection, or enter the active" +
                    " ingredient by its US name (paracetamol is acetaminophen)."
            );
        }

        DrugLabel a = labelA.get();
        DrugLabel b = labelB.get();
        Set<String> shared = ingredients(a);
        shared.retainAll(ingredients(b));
        if (!shared.isEmpty()) {
            return new InteractionAlert(
                nameA,
                nameB,
                Severity.HIGH,
                "Both contain " +
                    String.join(", ", shared) +
                    ". Taking both could mean a double dose.",
                SOURCE,
                false
            );
        }

        List<String> hitsFromA = findMentions(a, b, nameB);
        List<String> hitsFromB = findMentions(b, a, nameA);

        List<String> allEvidence = new ArrayList<>();
        Set<String> termsA = collectTerms(a, nameA);
        Set<String> termsB = collectTerms(b, nameB);

        hitsFromA.forEach(h ->
            allEvidence.add(
                nameA +
                    " label, " +
                    h +
                    ": \"" +
                    matchingSentence(sectionText(a, h), termsB) +
                    "\""
            )
        );
        hitsFromB.forEach(h ->
            allEvidence.add(
                nameB +
                    " label, " +
                    h +
                    ": \"" +
                    matchingSentence(sectionText(b, h), termsA) +
                    "\""
            )
        );

        if (allEvidence.isEmpty()) {
            if (a.getAllRiskText().isBlank() || b.getAllRiskText().isBlank()) {
                return InteractionAlert.unresolved(
                    nameA,
                    nameB,
                    "A label has no risk text to check."
                );
            }
            return new InteractionAlert(
                nameA,
                nameB,
                Severity.NONE,
                "No cross-mention found in checked label sections. Verify with a pharmacist.",
                SOURCE,
                false
            );
        }

        Severity severity = inferSeverity(a, b, hitsFromA, hitsFromB);
        String summary = String.join("\n    ", allEvidence);

        return new InteractionAlert(
            nameA,
            nameB,
            severity,
            summary,
            SOURCE,
            false
        );
    }

    public List<InteractionAlert> checkRegimen(List<String> drugs) {
        if (drugs == null || drugs.size() < 2) {
            return List.of();
        }
        List<InteractionAlert> alerts = new ArrayList<>();
        for (int i = 0; i < drugs.size(); i++) {
            for (int j = i + 1; j < drugs.size(); j++) {
                alerts.add(checkPair(drugs.get(i), drugs.get(j)));
            }
        }
        return alerts;
    }

    private List<String> findMentions(
        DrugLabel source,
        DrugLabel target,
        String targetQuery
    ) {
        Set<String> terms = collectTerms(target, targetQuery);
        if (terms.isEmpty()) {
            return List.of();
        }

        List<String> sections = new ArrayList<>();
        if (containsAnyTerm(source.getBoxedWarningText(), terms)) {
            sections.add("boxed_warning");
        }
        if (containsAnyTerm(source.getContraindicationsText(), terms)) {
            sections.add("contraindications");
        }
        if (containsAnyTerm(source.getDrugInteractionsText(), terms)) {
            sections.add("drug_interactions");
        }
        if (containsAnyTerm(source.getWarningsText(), terms)) {
            sections.add("warnings");
        }
        return sections;
    }

    private static String sectionText(DrugLabel label, String section) {
        return switch (section) {
            case "boxed_warning" -> label.getBoxedWarningText();
            case "contraindications" -> label.getContraindicationsText();
            case "drug_interactions" -> label.getDrugInteractionsText();
            case "warnings" -> label.getWarningsText();
            default -> "";
        };
    }

    private static String matchingSentence(String text, Set<String> terms) {
        return Pattern.compile("(?<=[.!?])\\s+(?=[A-Z])|\\n+")
            .splitAsStream(text)
            .filter(sentence -> containsAnyTerm(sentence, terms))
            .findFirst()
            .map(String::trim)
            .map(sentence -> shorten(sentence, terms))
            .orElse("");
    }

    private static Set<String> ingredients(DrugLabel label) {
        return label
            .getGenericNames()
            .stream()
            .flatMap(name ->
                Arrays.stream(name.toLowerCase(Locale.ROOT).split(",| and "))
            )
            .map(part -> part.trim().replaceFirst(SALT_SUFFIX, ""))
            .filter(part -> !part.isEmpty())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private Set<String> collectTerms(DrugLabel label, String fallbackQuery) {
        Set<String> terms = new LinkedHashSet<>();
        addNormalized(terms, fallbackQuery);
        for (String brand : label.getBrandNames()) {
            addNormalized(terms, brand);
        }
        for (String generic : label.getGenericNames()) {
            addNormalized(terms, generic);
        }
        terms.addAll(classes.labelWords(fallbackQuery));
        return terms;
    }

    private static void addNormalized(Set<String> terms, String value) {
        if (value == null) {
            return;
        }
        String norm = value.trim().toLowerCase(Locale.ROOT);
        if (norm.length() >= 3) {
            terms.add(norm);
            terms.add(
                norm.replaceFirst(
                    " (sodium|potassium|calcium|hydrochloride|sulfate|besylate|maleate|tartrate)$",
                    ""
                )
            );
        }
    }

    private static boolean containsAnyTerm(String text, Set<String> terms) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return terms.stream().anyMatch(lower::contains);
    }

    private static Severity inferSeverity(
        DrugLabel a,
        DrugLabel b,
        List<String> hitsFromA,
        List<String> hitsFromB
    ) {
        boolean inBoxed =
            hitsFromA.contains("boxed_warning") ||
            hitsFromB.contains("boxed_warning");
        boolean inContra =
            hitsFromA.contains("contraindications") ||
            hitsFromB.contains("contraindications");

        String combinedRisk = (
            a.getBoxedWarningText() +
            " " +
            b.getBoxedWarningText()
        ).toLowerCase(Locale.ROOT);
        if (
            inBoxed &&
            (combinedRisk.contains("avoid") ||
                combinedRisk.contains("contraindicated") ||
                combinedRisk.contains("fatal"))
        ) {
            return Severity.CRITICAL;
        }
        if (inBoxed || inContra) {
            return Severity.HIGH;
        }
        return Severity.MODERATE;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    private static String shorten(String sentence, Set<String> terms) {
        if (sentence.length() <= 300) {
            return sentence;
        }
        String lower = sentence.toLowerCase(Locale.ROOT);
        int hit = terms
            .stream()
            .mapToInt(lower::indexOf)
            .filter(i -> i >= 0)
            .min()
            .orElse(0);
        int from = Math.max(80, hit - 100);
        int to = Math.min(sentence.length(), Math.max(from, hit + 100));
        return (
            sentence.substring(0, 80) +
            " … " +
            sentence.substring(from, to) +
            " … (shortened, read the full label)"
        );
    }
}
