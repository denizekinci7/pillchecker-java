package pillchecker.model;

import java.util.Objects;

public class InteractionAlert {

    private final String drugA;
    private final String drugB;
    private final Severity severity;
    private final String summary;
    private final String evidenceSource;

    public InteractionAlert(
        String drugA,
        String drugB,
        Severity severity,
        String summary,
        String evidenceSource,
        boolean unresolved
    ) {
        this.drugA = normalize(drugA);
        this.drugB = normalize(drugB);
        this.severity = unresolved
            ? Severity.UNRESOLVED
            : Objects.requireNonNullElse(severity, Severity.UNRESOLVED);
        this.summary = normalize(summary);
        this.evidenceSource = normalize(evidenceSource);
    }

    public boolean isUnresolved() {
        return severity == Severity.UNRESOLVED;
    }

    public boolean requiresAttention() {
        return isUnresolved() || severity.isAtLeast(Severity.MODERATE);
    }

    public static InteractionAlert unresolved(
        String drugA,
        String drugB,
        String reason
    ) {
        String text =
            reason == null || reason.isBlank()
                ? "Could not verify interaction; label data unavailable."
                : reason;
        return new InteractionAlert(
            drugA,
            drugB,
            Severity.UNRESOLVED,
            text,
            "openFDA / local cache",
            true
        );
    }

    public String getDrugA() {
        return drugA;
    }

    public String getDrugB() {
        return drugB;
    }

    public Severity getSeverity() {
        return severity;
    }

    public String getSummary() {
        return summary;
    }

    public String getEvidenceSource() {
        return evidenceSource;
    }

    public String getStatusMessage() {
        return switch (severity) {
            case NONE -> "No interaction found in the checked label text. This does not guarantee safety.";
            case LOW -> "Low-severity interaction found. Read the details.";
            case MODERATE -> "Moderate interaction. Ask a pharmacist or doctor before combining.";
            case HIGH -> "High-risk interaction. Talk to a pharmacist or doctor before taking these together.";
            case CRITICAL -> "Critical interaction. Do not combine unless a doctor has told you to. Contact a pharmacist or doctor now.";
            case UNRESOLVED -> "Could not check this pair. Ask a pharmacist.";
        };
    }

    private static String normalize(String value) {
        return Objects.requireNonNullElse(value, "").trim();
    }
}
