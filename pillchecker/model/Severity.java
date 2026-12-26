package pillchecker.model;

public enum Severity {
    NONE(0, "None"),
    LOW(1, "Low"),
    MODERATE(2, "Moderate"),
    HIGH(3, "High"),
    CRITICAL(4, "Critical"),
    UNRESOLVED(-1, "Unresolved");

    private final int rank;
    private final String label;

    Severity(int rank, String label) {
        this.rank = rank;
        this.label = label;
    }

    public int getRank() {
        return rank;
    }

    public String getLabel() {
        return label;
    }

    public boolean isAtLeast(Severity other) {
        if (other == null) {
            return false;
        }
        if (this == UNRESOLVED || other == UNRESOLVED) {
            return this == other;
        }
        return this.rank >= other.rank;
    }
}
