package app.platform.sharedkernel.mail;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The rules of a mail text an organization writes for one workflow (AP2, ADR-0334), shared by the module that checks it
 * when it is saved and the module that fills it when a mail is sent: plain text, no link and no address, and a value
 * enters only through a placeholder.
 */
public final class MailWording {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([A-Za-z][A-Za-z0-9_]{0,59})}");
    private static final Pattern LINK = Pattern.compile("(?i)(https?:|ftp:|www\\.|://|@|\\bmailto)");
    private static final Pattern BRACE = Pattern.compile("[{}]");

    private MailWording() {
    }

    /** The names of the placeholders of a text, in the order they first appear. */
    public static Set<String> names(String text) {
        Set<String> names = new LinkedHashSet<>();
        Matcher found = PLACEHOLDER.matcher(text);
        while (found.find()) {
            names.add(found.group(1));
        }
        return names;
    }

    /** What is wrong with a text, in words that never repeat it; empty when it may be used. */
    public static Optional<String> problem(String text) {
        if (LINK.matcher(text).find()) {
            return Optional.of("Write no link and no address: the platform adds its own link.");
        }
        if (text.indexOf('<') >= 0 || text.indexOf('>') >= 0) {
            return Optional.of("The text is plain text: leave out the characters < and >.");
        }
        if (BRACE.matcher(PLACEHOLDER.matcher(text).replaceAll("")).find()) {
            return Optional.of("A { or } that is not part of a placeholder; write a placeholder as {name}.");
        }
        return Optional.empty();
    }

    /** The text with each placeholder replaced by its value, or by a dash when there is none. */
    public static String fill(String text, Map<String, String> values) {
        Matcher found = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (found.find()) {
            String value = values.get(found.group(1));
            found.appendReplacement(out, Matcher.quoteReplacement(value == null || value.isBlank() ? "-" : value));
        }
        found.appendTail(out);
        return out.toString();
    }
}
