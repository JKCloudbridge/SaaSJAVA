package app.platform.sheets.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The bounds of the references to cells of other templates (X1, ADR-0322). A bound that is reached is a refusal that
 * names the number; nothing is cut and nothing is silently ignored.
 *
 * @param maxPerTemplate the references to other templates one version of a template may hold (200)
 * @param maxPerFill the references a fill-in reads and keeps (200)
 * @param maxSourcesPerFill the fill-ins of other templates one save reads (24: twelve months of two templates)
 */
@ConfigurationProperties("platform.sheets.references")
record ReferenceProperties(@DefaultValue("200") int maxPerTemplate, @DefaultValue("200") int maxPerFill,
        @DefaultValue("24") int maxSourcesPerFill) {

    ReferenceProperties {
        range("max-per-template", maxPerTemplate, 1, 2_000);
        range("max-per-fill", maxPerFill, 1, 2_000);
        range("max-sources-per-fill", maxSourcesPerFill, 1, 200);
    }

    private static void range(String name, int value, int least, int most) {
        if (value < least || value > most) {
            throw new IllegalArgumentException("platform.sheets.references." + name + " must be " + least + " to "
                    + most);
        }
    }
}
