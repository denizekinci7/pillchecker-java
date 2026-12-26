package pillchecker.client;

import java.util.Locale;
import java.util.Map;

/** Local ingredient names (UK/Europe, Turkish, Russian) to the US names that labels use. */
final class DrugAliases {

    private static final Map<String, String> US_NAMES = Map.ofEntries(
        // UK and Europe
        Map.entry("paracetamol", "acetaminophen"),
        Map.entry("salbutamol", "albuterol"),
        Map.entry("adrenaline", "epinephrine"),
        Map.entry("glyceryl trinitrate", "nitroglycerin"),
        Map.entry("rifampicin", "rifampin"),
        Map.entry("pethidine", "meperidine"),
        Map.entry("ciclosporin", "cyclosporine"),
        Map.entry("glibenclamide", "glyburide"),
        Map.entry("aciclovir", "acyclovir"),
        // Turkish
        Map.entry("parasetamol", "acetaminophen"),
        Map.entry("varfarin", "warfarin"),
        Map.entry("asetilsalisilik asit", "aspirin"),
        Map.entry("naproksen", "naproxen"),
        Map.entry("diklofenak", "diclofenac"),
        Map.entry("amoksisilin", "amoxicillin"),
        Map.entry("nitrogliserin", "nitroglycerin"),
        // Russian
        Map.entry("парацетамол", "acetaminophen"),
        Map.entry("ибупрофен", "ibuprofen"),
        Map.entry("варфарин", "warfarin"),
        Map.entry("аспирин", "aspirin"),
        Map.entry("ацетилсалициловая кислота", "aspirin"),
        Map.entry("напроксен", "naproxen"),
        Map.entry("диклофенак", "diclofenac"),
        Map.entry("метформин", "metformin"),
        Map.entry("амоксициллин", "amoxicillin"),
        Map.entry("силденафил", "sildenafil"),
        Map.entry("нитроглицерин", "nitroglycerin")
    );

    static String toUsName(String name) {
        // Turkish capital İ would otherwise lowercase to two characters
        String cleaned = name.trim().replace('İ', 'I');
        String key = cleaned.toLowerCase(Locale.ROOT);
        return US_NAMES.getOrDefault(key, cleaned);
    }
}
