package app.platform.sheets.internal.formula;

/**
 * The choices written with a reference to a cell of another template (X1, ADR-0322): whether only approved fill-ins
 * count, and which month of a yearly sheet is meant. Closed data in one canonical spelling: an optional {@code a}
 * (approved only) and then at most one of {@code c} (this cell's month), {@code m1} to {@code m12} (the N-th month of
 * the year) and {@code y} (the total of the year). The spelling is what is stored; the author writes it as
 * {@code approved}, {@code column}, {@code month=4}, {@code year} inside the brackets, and the translators turn one
 * into the other. Nothing here knows what a template is.
 *
 * @param approvedOnly only fill-ins that were approved are read
 * @param period which period of the source is meant, when the two templates are kept for different periods
 * @param month the month of {@link Period#MONTH}, 1 to 12; 0 for the other choices
 */
public record ExternalOptions(boolean approvedOnly, Period period, int month) {

    /** Which period of the source is read. */
    public enum Period {
        /** The platform's own rule for the two periods (same month, same year, the year that holds the month). */
        DEFAULT,
        /** The month this cell stands in, from the period axis of the sheet. */
        COLUMN,
        /** One named month of the target's year. */
        MONTH,
        /** The total of the months of the target's year. */
        YEAR
    }

    /** No choice made: the platform's own rule, any status. */
    public static final ExternalOptions NONE = new ExternalOptions(false, Period.DEFAULT, 0);

    /**
     * Reads the stored spelling.
     *
     * @param text the spelling, or null or empty for no choice
     * @return the choices
     * @throws FormulaRefused {@code reference_option} for a spelling that is not one of the closed set, or that is not
     *         the canonical one
     */
    public static ExternalOptions parse(String text) {
        if (text == null || text.isEmpty()) {
            return NONE;
        }
        int at = 0;
        boolean approved = text.charAt(0) == 'a';
        if (approved) {
            at = 1;
        }
        String rest = text.substring(at);
        ExternalOptions made;
        if (rest.isEmpty()) {
            made = new ExternalOptions(approved, Period.DEFAULT, 0);
        } else if (rest.equals("c")) {
            made = new ExternalOptions(approved, Period.COLUMN, 0);
        } else if (rest.equals("y")) {
            made = new ExternalOptions(approved, Period.YEAR, 0);
        } else if (rest.charAt(0) == 'm' && rest.length() <= 3 && rest.length() >= 2 && onlyDigits(rest, 1)) {
            int month = Integer.parseInt(rest.substring(1));
            if (month < 1 || month > 12 || !rest.equals("m" + month)) {
                throw new FormulaRefused("reference_option");
            }
            made = new ExternalOptions(approved, Period.MONTH, month);
        } else {
            throw new FormulaRefused("reference_option");
        }
        return made;
    }

    /** The one canonical spelling; empty for no choice. */
    public String spelling() {
        String period = switch (this.period) {
            case DEFAULT -> "";
            case COLUMN -> "c";
            case MONTH -> "m" + month;
            case YEAR -> "y";
        };
        return (approvedOnly ? "a" : "") + period;
    }

    private static boolean onlyDigits(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    /** The shape of the permanent identifier of an owner: a lower case UUID. */
    public static boolean ownerShape(String s) {
        if (s == null || s.length() != 36) {
            return false;
        }
        for (int i = 0; i < 36; i++) {
            char c = s.charAt(i);
            boolean dash = i == 8 || i == 13 || i == 18 || i == 23;
            if (dash ? c != '-' : !(c >= '0' && c <= '9' || c >= 'a' && c <= 'f')) {
                return false;
            }
        }
        return true;
    }
}
