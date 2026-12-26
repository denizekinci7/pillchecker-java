package pillchecker;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Scanner;
import java.util.stream.Stream;
import pillchecker.cache.LocalCache;
import pillchecker.cache.MedicationList;
import pillchecker.client.OpenFdaClient;
import pillchecker.client.RxNormClient;
import pillchecker.model.InteractionAlert;
import pillchecker.model.Severity;
import pillchecker.service.InteractionChecker;

public class Main {

    private static boolean showDetails = false;

    private static final Path CACHE_DIR = Path.of(
        System.getProperty("user.home"),
        ".pillchecker",
        "cache"
    );

    private static final MedicationList SAVED = new MedicationList();
    private static final RxNormClient RX_NORM = new RxNormClient();
    private static final InteractionChecker CHECKER = new InteractionChecker(
        new LocalCache(CACHE_DIR, Duration.ofDays(7)),
        new OpenFdaClient()
    );

    public static void main(String[] args) {
        showDetails = Arrays.asList(args).contains("--details");
        args = Arrays.stream(args)
            .filter(a -> !a.equals("--details"))
            .toArray(String[]::new);
        if (args.length == 0) {
            runMenu();
            return;
        }
        boolean hasCommand = args[0].startsWith("--");
        String names = String.join(
            ",",
            Arrays.copyOfRange(args, hasCommand ? 1 : 0, args.length)
        );
        run(hasCommand ? args[0] : "--together", split(names));
    }

    private static void runMenu() {
        Scanner in = new Scanner(System.in);
        while (true) {
            System.out.println(
                """

                1) Check drugs together
                2) Check a new drug against my list
                3) Add to my list
                4) Remove from my list
                5) Show my list
                6) Show or hide label quotes
                0) Quit"""
            );
            switch (ask(in, "Choose: ")) {
                case "1" -> run(
                    "--together",
                    split(ask(in, "Drugs (comma-separated): "))
                );
                case "2" -> run("--check", split(ask(in, "New drug: ")));
                case "3" -> run(
                    "--add",
                    split(ask(in, "Add (comma-separated): "))
                );
                case "4" -> run(
                    "--remove",
                    split(ask(in, "Remove (comma-separated): "))
                );
                case "5" -> run("--list", List.of());
                case "6" -> {
                    showDetails = !showDetails;
                    System.out.println(
                        "Label quotes " + (showDetails ? "on." : "off.")
                    );
                }
                case "0" -> {
                    return;
                }
                default -> System.out.println("Please choose 0-5.");
            }
        }
    }

    /** Returns "0" (quit) when input has ended. */
    private static String ask(Scanner in, String prompt) {
        System.out.print(prompt);
        return in.hasNextLine() ? in.nextLine().trim() : "0";
    }

    private static List<String> split(String input) {
        return Arrays.stream(input.split(","))
            .map(String::trim)
            .filter(s -> !s.isBlank())
            .toList();
    }

    private static void run(String command, List<String> names) {
        switch (command) {
            case "--add" -> {
                names.forEach(SAVED::add);
                SAVED.print();
            }
            case "--remove" -> {
                names.forEach(SAVED::remove);
                SAVED.print();
            }
            case "--list" -> SAVED.print();
            case "--check" -> checkAgainstList(names);
            case "--together" -> checkTogether(names);
            default -> System.out.println("Unknown command: " + command);
        }
    }

    private static void checkTogether(List<String> names) {
        if (names.size() < 2) {
            System.out.println("Enter at least two drug names.");
            return;
        }
        List<String> drugs = names.stream().map(RX_NORM::toIngredient).toList();
        printReport(drugs, CHECKER.checkRegimen(drugs));
    }

    private static void checkAgainstList(List<String> names) {
        List<String> saved = SAVED.all();
        if (names.size() != 1 || saved.isEmpty()) {
            System.out.println(
                "Add medications to your list first, then check one new drug."
            );
            return;
        }
        List<String> drugs = Stream.concat(names.stream(), saved.stream())
            .map(RX_NORM::toIngredient)
            .toList();
        List<InteractionAlert> alerts = drugs
            .stream()
            .skip(1)
            .map(other -> CHECKER.checkPair(drugs.get(0), other))
            .toList();
        printReport(drugs, alerts);
    }

    private static void printReport(
        List<String> drugs,
        List<InteractionAlert> alerts
    ) {
        System.out.println("=== Pill Label & Drug Safety Report ===");
        System.out.println("Regimen: " + String.join(", ", drugs));
        System.out.println(
            "Note: levels are estimated from label sections." +
                " A lower level does not mean safer."
        );
        System.out.println();
        printSection(
            "--- Checked Pairs (highest severity first) ---",
            alerts
                .stream()
                .filter(a -> !a.isUnresolved())
                .sorted(
                    Comparator.comparingInt((InteractionAlert a) ->
                        a.getSeverity().getRank()
                    ).reversed()
                )
                .toList()
        );
        printSection(
            "--- Unresolved Pairs (manual verification required) ---",
            alerts.stream().filter(InteractionAlert::isUnresolved).toList()
        );
    }

    private static void printSection(
        String title,
        List<InteractionAlert> alerts
    ) {
        if (alerts.isEmpty()) {
            return;
        }
        System.out.println(title);
        alerts.forEach(Main::printAlert);
        System.out.println();
    }

    private static void printAlert(InteractionAlert alert) {
        Severity sev = alert.getSeverity();
        System.out.printf(
            "[%s | rank=%d] %s + %s%n",
            sev.getLabel(),
            sev.getRank(),
            alert.getDrugA(),
            alert.getDrugB()
        );
        System.out.println("  Status:  " + alert.getStatusMessage());
        String summary = alert.getSummary();
        if (showDetails || alert.isUnresolved()) {
            System.out.println("  Details: " + summary);
            System.out.println("  Source:  " + alert.getEvidenceSource());
        } else if (
            summary.startsWith("Known risk:") ||
            summary.startsWith("Both contain")
        ) {
            System.out.println(
                "  Why:     " + summary.lines().findFirst().orElse("")
            );
        }
    }
}
