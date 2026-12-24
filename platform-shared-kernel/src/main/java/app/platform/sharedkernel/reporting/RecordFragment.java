package app.platform.sharedkernel.reporting;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The records of one object that a viewer may read, as a piece of a statement (R1, ADR-0307 decision 2): the text of
 * a {@code select} that gives the identifiers, and its parameters. Another module embeds it as
 * {@code fill_id in (<sql>)} and so counts only what the viewer may see, without naming the record table and without a
 * second rule for who may see a record.
 *
 * <p><strong>It is closed.</strong> The text is made of the fixed fragments of the record store and numbered
 * parameters ({@code :q1}, {@code :q2}, ...); nothing a person typed is ever part of it, every value travels as a
 * parameter. The constructor refuses anything else (a quote that is not one of the fixed literals, a semicolon, a
 * comment, a parameter that is not declared or a declared one that is not used, a value of a kind no fragment takes),
 * so a fragment that was not made by the record store cannot be built by mistake.
 *
 * @param object the API name of the record's object the identifiers belong to
 * @param sql the text of the select
 * @param parameters the value of each numbered parameter
 */
public record RecordFragment(String object, String sql, Map<String, Object> parameters) {

    private static final Pattern PARAMETER = Pattern.compile(":([A-Za-z][A-Za-z0-9_]*)");
    private static final Pattern NUMBERED = Pattern.compile("q[1-9][0-9]{0,3}");
    // The only literals the fixed fragments hold: the separator of a list of identifiers and the names of the types
    // a stored text is checked against.
    private static final Pattern FIXED_LITERAL = Pattern.compile("','|'(numeric|date|timestamptz|uuid|boolean)'");
    private static final Pattern FORBIDDEN = Pattern.compile(";|--|/\\*|\\*/|\\\\|\\$");
    private static final int MAX_CHARS = 20_000;
    private static final int MAX_PARAMETERS = 200;

    /** Checks the shape and copies what is given. */
    public RecordFragment {
        if (object == null || !object.matches("[A-Z][A-Za-z0-9_]{0,59}")) {
            throw new IllegalArgumentException("A fragment names the object it is for.");
        }
        if (sql == null || sql.isBlank() || sql.length() > MAX_CHARS) {
            throw new IllegalArgumentException("A fragment has text of a bounded size.");
        }
        if (FORBIDDEN.matcher(sql).find() || FIXED_LITERAL.matcher(sql).replaceAll("").indexOf('\'') >= 0
                || !sql.startsWith("select ")) {
            throw new IllegalArgumentException("A fragment holds only the fixed fragments of the record store.");
        }
        parameters = parameters == null ? Map.of() : Map.copyOf(new TreeMap<>(parameters));
        if (parameters.size() > MAX_PARAMETERS) {
            throw new IllegalArgumentException("A fragment has a bounded number of parameters.");
        }
        java.util.Set<String> used = new java.util.HashSet<>();
        Matcher matcher = PARAMETER.matcher(sql);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (!NUMBERED.matcher(name).matches() || !parameters.containsKey(name)) {
                throw new IllegalArgumentException("A fragment uses only its own numbered parameters.");
            }
            used.add(name);
        }
        if (!used.equals(parameters.keySet())) {
            throw new IllegalArgumentException("A fragment declares only the parameters it uses.");
        }
        for (Object value : parameters.values()) {
            if (!(value instanceof String || value instanceof UUID || value instanceof Number
                    || value instanceof Boolean || value instanceof List<?>)) {
                throw new IllegalArgumentException("A fragment's parameter is a text, an identifier, a number, a "
                        + "yes or no or a list of those.");
            }
        }
    }

    /** Prints the shape only: the parameters can name people. */
    @Override
    public String toString() {
        return "RecordFragment[" + object + ", " + parameters.size() + " parameters]";
    }
}
