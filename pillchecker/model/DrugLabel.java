package pillchecker.model;

import java.io.Serializable;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class DrugLabel implements Serializable {

    private static final long serialVersionUID = 1L;
    private final String splSetId;
    private final List<String> brandNames;
    private final List<String> genericNames;
    private final List<String> rxcuis;
    private final String drugInteractionsText;
    private final String warningsText;
    private final String contraindicationsText;
    private final String boxedWarningText;
    private final long lastFetchedTimestamp;

    public DrugLabel(
        String splSetId,
        List<String> brandNames,
        List<String> genericNames,
        List<String> rxcuis,
        String drugInteractionsText,
        String warningsText,
        String contraindicationsText,
        String boxedWarningText,
        long lastFetchedTimestamp
    ) {
        this.splSetId = Objects.requireNonNullElse(splSetId, "").trim();
        this.brandNames = copyOrEmpty(brandNames);
        this.genericNames = copyOrEmpty(genericNames);
        this.rxcuis = copyOrEmpty(rxcuis);
        this.drugInteractionsText = Objects.requireNonNullElse(
            drugInteractionsText,
            ""
        );
        this.warningsText = Objects.requireNonNullElse(warningsText, "");
        this.contraindicationsText = Objects.requireNonNullElse(
            contraindicationsText,
            ""
        );
        this.boxedWarningText = Objects.requireNonNullElse(
            boxedWarningText,
            ""
        );
        this.lastFetchedTimestamp = lastFetchedTimestamp;
    }

    public boolean matchesName(String query) {
        if (query == null || query.isBlank()) {
            return false;
        }
        String name = query.trim();
        return (
            containsIgnoreCase(brandNames, name) ||
            containsIgnoreCase(genericNames, name)
        );
    }

    public String getAllRiskText() {
        return Stream.of(
            boxedWarningText,
            contraindicationsText,
            drugInteractionsText,
            warningsText
        )
            .filter(s -> !s.isBlank())
            .collect(Collectors.joining("\n\n"));
    }

    public String getSplSetId() {
        return splSetId;
    }

    public List<String> getBrandNames() {
        return brandNames;
    }

    public List<String> getGenericNames() {
        return genericNames;
    }

    public List<String> getRxcuis() {
        return rxcuis;
    }

    public String getDrugInteractionsText() {
        return drugInteractionsText;
    }

    public String getWarningsText() {
        return warningsText;
    }

    public String getContraindicationsText() {
        return contraindicationsText;
    }

    public String getBoxedWarningText() {
        return boxedWarningText;
    }

    public long getLastFetchedTimestamp() {
        return lastFetchedTimestamp;
    }

    private static List<String> copyOrEmpty(List<String> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return source
            .stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList();
    }

    private static boolean containsIgnoreCase(
        List<String> values,
        String name
    ) {
        return values.stream().anyMatch(name::equalsIgnoreCase);
    }

    private static String mergeWarnings(
        List<String> warnings,
        List<String> warningsAndCautions
    ) {
        return Stream.of(warnings, warningsAndCautions)
            .filter(Objects::nonNull)
            .flatMap(List::stream)
            .filter(Objects::nonNull)
            .collect(Collectors.joining("\n\n"));
    }
}
