package app.platform.testsupport;

import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.context.ApplicationListener;
import org.springframework.core.Ordered;

/**
 * Makes a test that names its own log file ({@code logging.file.name}) get that file, whatever ran before it.
 *
 * <p>The integration tests share one JVM, and so one logging system. Spring Boot configures the logging system once and
 * leaves it alone until some application context is closed (which the test context cache does only when it drops the
 * oldest of its contexts). A test context that starts in between therefore keeps the previous file: its own is never
 * made and a leak test fails with "no such file", or not, depending on how many contexts ran before it. This listener
 * asks for a new configuration exactly when a context names a log file that is not the one applied last, and runs
 * before the framework's own logging listener. A second instance of the application started by a test with no file of
 * its own, or with the same one, changes nothing.
 */
public final class FreshLoggingPerLogFile implements ApplicationListener<ApplicationEnvironmentPreparedEvent>, Ordered {

    private static final AtomicReference<String> APPLIED = new AtomicReference<>();

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        String file = event.getEnvironment().getProperty("logging.file.name");
        if (file == null || file.isBlank()) {
            return;
        }
        if (!file.equals(APPLIED.getAndSet(file))) {
            LoggingSystem.get(event.getSpringApplication().getClassLoader()).cleanUp();
        }
    }

    /** Before the framework's logging listener, which runs at the highest precedence plus 20. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }
}
