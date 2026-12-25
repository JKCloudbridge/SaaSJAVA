package app.platform.solution.internal;

import app.platform.sharedkernel.solution.ShippedDashboardFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the dashboards a solution brings, {@code solutions/<key>/dashboards/<name>.json} (R4, ADR-0318), and checks
 * only what is true of any such file: it is one JSON object of bounded size, it names an application of its own
 * solution, and its {@code key} is its file name. What a dashboard means (its reports, tiles and filters) is judged by
 * the module that owns reports and dashboards; this module holds no word of any one solution and only carries the text.
 *
 * <p>Every message names the solution and the file and never repeats a text of the file.
 */
final class DashboardLoader {

    static final String LOCATION = "classpath*:solutions/*/dashboards/*.json";

    /** The largest file; a real dashboard is a few tens of kilobytes at most. */
    static final int MOST_BYTES = 200_000;

    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]{0,59}");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private DashboardLoader() {
    }

    /** Reads every file the default location finds. */
    static List<ShippedDashboardFile> load(Solutions solutions) {
        return load(solutions, LOCATION);
    }

    /** The same for the files a pattern finds (the tests point it at deliberately broken files). */
    static List<ShippedDashboardFile> load(Solutions solutions, String location) {
        try {
            List<ShippedDashboardFile> loaded = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for (Resource file : new PathMatchingResourcePatternResolver().getResources(location)) {
                ShippedDashboardFile one = read(solutions, file);
                if (!seen.add(one.application() + "/" + one.key())) {
                    throw new IllegalStateException("solution '" + one.solution() + "': the dashboard '" + one.key()
                            + "' is brought twice for one application");
                }
                loaded.add(one);
            }
            return List.copyOf(loaded);
        } catch (IOException e) {
            throw new IllegalStateException("The dashboard files could not be read", e);
        }
    }

    private static ShippedDashboardFile read(Solutions solutions, Resource file) throws IOException {
        String[] parts = file.getURL().toString().split("/");
        String solution = parts.length < 3 ? "?" : parts[parts.length - 3];
        String name = parts[parts.length - 1];
        String where = "solution '" + solution + "' dashboard file '" + name + "'";
        byte[] bytes = file.getInputStream().readAllBytes();
        if (bytes.length > MOST_BYTES) {
            throw new IllegalStateException(where + ": the file is larger than " + MOST_BYTES + " bytes");
        }
        JsonNode root;
        try {
            root = JSON.readTree(new String(bytes, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            // The parser's message quotes the text it stopped at: it is not repeated.
            throw new IllegalStateException(where + ": the file is not valid JSON");
        }
        if (root == null || !root.isObject()) {
            throw new IllegalStateException(where + ": the file is one JSON object");
        }
        String application = text(root, "application", where);
        String key = text(root, "key", where);
        if (!KEY.matcher(key).matches() || !(key + ".json").equals(name)) {
            throw new IllegalStateException(where + ": 'key' is a lower-case key and the name of the file");
        }
        SolutionBundle bundle = solutions.bundle(solution).orElseThrow(() -> new IllegalStateException(where
                + ": the folder has no solution file"));
        if (bundle.applications().stream().noneMatch(one -> one.apiName().equals(application))) {
            throw new IllegalStateException(where + ": 'application' is one of the applications of the solution");
        }
        return new ShippedDashboardFile(solution, application, key, new String(bytes, StandardCharsets.UTF_8));
    }

    private static String text(JsonNode root, String name, String where) {
        JsonNode node = root.path(name);
        if (!node.isString() || node.asString().isBlank()) {
            throw new IllegalStateException(where + ": '" + name + "' is a text");
        }
        return node.asString();
    }
}
