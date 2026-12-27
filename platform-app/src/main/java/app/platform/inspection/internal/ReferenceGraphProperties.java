package app.platform.inspection.internal;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The bound of the reads between templates (X1, ADR-0322). A chain longer than it is refused at publish with the
 * number; nothing is cut.
 *
 * @param maxChainDepth the most templates that may read one another in a row (5): A reads B reads C is a chain of two
 */
@ConfigurationProperties("platform.inspection.references")
record ReferenceGraphProperties(@DefaultValue("5") int maxChainDepth) {

    ReferenceGraphProperties {
        if (maxChainDepth < 1 || maxChainDepth > 20) {
            throw new IllegalArgumentException("platform.inspection.references.max-chain-depth must be 1 to 20");
        }
    }
}
