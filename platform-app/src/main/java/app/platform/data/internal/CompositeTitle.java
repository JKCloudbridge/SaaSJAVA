package app.platform.data.internal;

import app.platform.data.QueryFilter;
import app.platform.metadata.TitlePart;
import java.time.DateTimeException;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * The name of a record that one field does not tell apart (ADR-0326): how the parts an object declares are written one
 * after another, and how what a person types is looked for in them. Pure: it reads no record and decides nothing about
 * who may see one. The parts it is given are those the member may read.
 */
final class CompositeTitle {

    /** Between parts that are not one name, such as a fill-in's name and its plant. */
    private static final String BETWEEN = " \u00b7 ";
    /** Keeps the condition within the bounds of a filter (ADR-0100). */
    private static final int MAX_WORDS = 4;
    private static final int MAX_CODES = 100;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.US);

    private final List<TitlePart> parts;
    private final Function<TitlePart, Map<String, String>> labels;

    /**
     * @param parts the parts the member may read, in order
     * @param labels for a part that names a picklist: each stored code with its label
     */
    CompositeTitle(List<TitlePart> parts, Function<TitlePart, Map<String, String>> labels) {
        this.parts = List.copyOf(parts);
        this.labels = labels;
    }

    /** The fields to read. */
    List<String> fields() {
        return parts.stream().map(TitlePart::field).toList();
    }

    /**
     * The name, or null when the record has a value in none of the parts. Plain parts next to each other are one name
     * ("first last"); a part that needs explaining is set apart.
     */
    String of(Map<String, Object> values) {
        StringBuilder name = new StringBuilder();
        boolean plainBefore = false;
        for (TitlePart part : parts) {
            Object value = values.get(part.field());
            if (value == null || String.valueOf(value).isBlank()) {
                continue;
            }
            if (!name.isEmpty()) {
                name.append(plainBefore && part.plain() ? " " : BETWEEN);
            }
            name.append(written(part, String.valueOf(value)));
            plainBefore = part.plain();
        }
        return name.isEmpty() ? null : name.toString();
    }

    /**
     * The condition that finds what was typed: every word in at least one part. A part written from a list is looked
     * for in the labels of the list; a month in its stored form or by its English name. A text is compared exactly by
     * the record store, so a word is also tried in small letters, in capitals and with a capital first letter. Empty
     * text is no condition. A word that no part can hold matches nothing, which is said with a condition no record
     * meets.
     */
    QueryFilter matching(String typed) {
        String text = typed == null ? "" : typed.strip();
        if (text.isEmpty()) {
            return null;
        }
        String[] words = text.split("\\s+");
        List<QueryFilter> all = new ArrayList<>();
        for (int index = 0; index < words.length && index < MAX_WORDS; index++) {
            all.add(anyPart(words[index]));
        }
        return all.size() == 1 ? all.get(0) : QueryFilter.and(all);
    }

    private QueryFilter anyPart(String word) {
        List<QueryFilter> any = new ArrayList<>();
        for (TitlePart part : parts) {
            if (part.labelsFrom() == null) {
                for (String variant : cases(word)) {
                    any.add(QueryFilter.on(part.field(), QueryFilter.Op.CONTAINS, variant));
                }
                if (part.month()) {
                    monthNamed(word).ifPresent(month -> any.add(QueryFilter.on(part.field(), QueryFilter.Op.CONTAINS,
                            String.format(Locale.ROOT, "-%02d", month.getValue()))));
                }
            } else {
                Object[] codes = codesFor(part, word);
                if (codes.length > 0) {
                    any.add(QueryFilter.on(part.field(), QueryFilter.Op.IN, codes));
                }
            }
        }
        if (any.isEmpty()) {
            // Only listed parts, and none has such a label: the word itself is in no code.
            return QueryFilter.on(parts.get(0).field(), QueryFilter.Op.EQ, word);
        }
        return any.size() == 1 ? any.get(0) : QueryFilter.or(any);
    }

    private static Set<String> cases(String word) {
        Set<String> variants = new LinkedHashSet<>();
        variants.add(word);
        variants.add(word.toLowerCase(Locale.ROOT));
        variants.add(word.toUpperCase(Locale.ROOT));
        variants.add(word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1).toLowerCase(Locale.ROOT));
        return variants;
    }

    /** The month whose English name starts with the word, for a word of three letters or more. */
    private static Optional<Month> monthNamed(String word) {
        String wanted = word.toLowerCase(Locale.ROOT);
        if (wanted.length() < 3) {
            return Optional.empty();
        }
        return Arrays.stream(Month.values())
                .filter(month -> month.getDisplayName(TextStyle.FULL, Locale.US).toLowerCase(Locale.ROOT)
                        .startsWith(wanted))
                .findFirst();
    }

    /** The stored codes whose label or code holds the word. */
    private Object[] codesFor(TitlePart part, String word) {
        String wanted = word.toLowerCase(Locale.ROOT);
        return labels.apply(part).entrySet().stream()
                .filter(entry -> entry.getKey().toLowerCase(Locale.ROOT).contains(wanted)
                        || entry.getValue().toLowerCase(Locale.ROOT).contains(wanted))
                .map(Map.Entry::getKey).limit(MAX_CODES).toArray();
    }

    private String written(TitlePart part, String value) {
        if (part.labelsFrom() != null) {
            return labels.apply(part).getOrDefault(value, value);
        }
        if (part.month()) {
            try {
                return MONTH.format(YearMonth.parse(value));
            } catch (DateTimeException notAMonth) {
                return value;
            }
        }
        return value;
    }
}
