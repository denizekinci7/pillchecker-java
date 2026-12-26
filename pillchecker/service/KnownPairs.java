package pillchecker.service;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import pillchecker.model.InteractionAlert;
import pillchecker.model.Severity;

/** A few well-known dangerous pairs. A rule can raise a level, never lower it. */
final class KnownPairs {

    private record Rule(
        Set<String> first,
        Set<String> second,
        Severity severity,
        String reason,
        String source
    ) {
        boolean matches(String a, String b) {
            return (
                (first.contains(a) && second.contains(b)) ||
                (first.contains(b) && second.contains(a))
            );
        }
    }

    private static final List<Rule> RULES = List.of(
        new Rule(
            Set.of("warfarin"),
            Set.of(
                "aspirin",
                "ibuprofen",
                "naproxen",
                "diclofenac",
                "celecoxib",
                "indomethacin",
                "piroxicam"
            ),
            Severity.HIGH,
            "Risk of serious bleeding. Do not combine unless your doctor told you to.",
            "https://louisville.edu/medicine/polypharmacy/learn-about-polypharmacy/high-risk-medication/warfarin"
        ),
        new Rule(
            Set.of("sildenafil"),
            Set.of(
                "nitroglycerin",
                "isosorbide mononitrate",
                "isosorbide dinitrate"
            ),
            Severity.CRITICAL,
            "Can cause a dangerous drop in blood pressure. Do not combine.",
            "https://labeling.pfizer.com/ShowLabeling.aspx?id=652"
        ),
        new Rule(
            Set.of(
                "oxycodone",
                "hydrocodone",
                "codeine",
                "morphine",
                "fentanyl",
                "tramadol"
            ),
            Set.of("alprazolam", "clonazepam", "lorazepam", "diazepam"),
            Severity.HIGH,
            "Can slow or stop breathing. Combine only under close medical supervision.",
            "https://www.fda.gov/drugs/drug-safety-and-availability/fda-drug-safety-communication-fda-warns-about-serious-risks-and-death-when-combining-opioid-pain-or"
        )
    );

    static InteractionAlert apply(InteractionAlert alert) {
        String a = alert.getDrugA().toLowerCase(Locale.ROOT);
        String b = alert.getDrugB().toLowerCase(Locale.ROOT);
        for (Rule rule : RULES) {
            if (!rule.matches(a, b)) {
                continue;
            }
            boolean raise =
                alert.isUnresolved() ||
                rule.severity().getRank() > alert.getSeverity().getRank();
            return new InteractionAlert(
                alert.getDrugA(),
                alert.getDrugB(),
                raise ? rule.severity() : alert.getSeverity(),
                "Known risk: " +
                    rule.reason() +
                    " (" +
                    rule.source() +
                    ")\n    " +
                    alert.getSummary(),
                alert.getEvidenceSource() + " + built-in rule",
                false
            );
        }
        return alert;
    }
}
