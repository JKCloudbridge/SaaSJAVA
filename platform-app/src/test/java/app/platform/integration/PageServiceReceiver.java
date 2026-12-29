package app.platform.integration;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The organization's own service in the page service tests (CP1): a small web service started by the test on this
 * machine that answers as it is told (a status, a media type and a body, a delay, a redirect, a very large answer),
 * remembers every call (headers and exact body bytes) and verifies a signature <em>independently</em> of the
 * platform's code, with the steps the guide gives a service. It is no real service and has no name; the platform
 * reaches it over plain HTTP because the test profile names its address as a development host (the rules for a real
 * address are tested at {@code EgressClient}).
 */
public final class PageServiceReceiver implements AutoCloseable {

    /** One call as it arrived. */
    public record Received(String method, String path, Map<String, String> headers, byte[] body, Instant at) {

        /** The value of a header, by name without regard to case, or null. */
        public String header(String name) {
            return headers.get(name.toLowerCase(Locale.ROOT));
        }

        /** The body as text. */
        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }

        /** Prints the identity only: the body is a message from a person's page. */
        @Override
        public String toString() {
            return "Received[" + header("Platform-Call-Id") + "]";
        }
    }

    private final ServerSocket server;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final AtomicInteger requests = new AtomicInteger();
    private volatile int status = 200;
    private volatile String contentType = "application/json";
    private volatile String body = "{\"ok\":true}";
    private volatile long delayMillis;
    private volatile String redirectTo;
    private volatile boolean largeAnswer;
    private volatile boolean outage;

    /** Starts the service on a free port of this machine. */
    public PageServiceReceiver() {
        try {
            server = new ServerSocket(0, 128, InetAddress.getByName("127.0.0.1"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        Thread.ofVirtual().name("page-service-receiver").start(this::accept);
    }

    /** The address of the service with a path: what an administrator types into the form. */
    public String address(String path) {
        return "http://127.0.0.1:" + server.getLocalPort() + path;
    }

    /** Answers every later call with this status, media type and body, until another is set. */
    public void answer(int answerStatus, String answerContentType, String answerBody) {
        this.status = answerStatus;
        this.contentType = answerContentType;
        this.body = answerBody;
        this.redirectTo = null;
        this.largeAnswer = false;
    }

    /** Every answer waits this long first. */
    public void delay(long millis) {
        this.delayMillis = millis;
    }

    /** Answers every call with a redirect to this address. */
    public void redirectTo(String address) {
        this.redirectTo = address;
    }

    /** Answers with a very large JSON document (300 kilobytes). */
    public void largeAnswer(boolean on) {
        this.largeAnswer = on;
    }

    /** An outage: the connection is cut without any answer. */
    public void outage(boolean on) {
        this.outage = on;
    }

    /** Every call that arrived so far, oldest first (a test is among them). */
    public List<Received> received() {
        return List.copyOf(received);
    }

    /** The calls that are not a test. */
    public List<Received> calls() {
        return received.stream().filter(one -> !one.text().contains("\"type\":\"ping\"")).toList();
    }

    /** How many requests came, answered or not. */
    public int requests() {
        return requests.get();
    }

    /** Forgets what was received (the requests counter stays). */
    public void clear() {
        received.clear();
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                Socket socket = server.accept();
                Thread.ofVirtual().start(() -> serve(socket));
            } catch (IOException closed) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            socket.setSoTimeout(30_000);
            handle(socket);
        } catch (IOException ignored) {
            // A caller that goes away mid-answer is the expected end of a call that gave up.
        }
    }

    private void handle(Socket socket) throws IOException {
        InputStream in = socket.getInputStream();
        requests.incrementAndGet();
        String[] requestLine = line(in).split(" ", 3);
        String method = requestLine[0];
        String target = requestLine.length > 1 ? requestLine[1] : "/";
        int query = target.indexOf('?');
        String path = query < 0 ? target : target.substring(0, query);
        Map<String, String> headers = new LinkedHashMap<>();
        for (String header = line(in); !header.isEmpty(); header = line(in)) {
            int colon = header.indexOf(':');
            if (colon > 0) {
                headers.put(header.substring(0, colon).trim().toLowerCase(Locale.ROOT),
                        header.substring(colon + 1).trim());
            }
        }
        String length = headers.get("content-length");
        byte[] request = length == null ? new byte[0] : in.readNBytes(Integer.parseInt(length));
        received.add(new Received(method, path, headers, request, Instant.now()));
        if (outage) {
            return;
        }
        if (delayMillis > 0) {
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        // A cookie and a header the platform must never pass on to a browser.
        String extra = "Set-Cookie: tracker=1\r\nX-Service-Secret: never-forwarded\r\n";
        if (redirectTo != null) {
            write(socket, 302, extra + "Location: " + redirectTo + "\r\n", new byte[0]);
            return;
        }
        byte[] answer = largeAnswer ? ("{\"x\":\"" + "x".repeat(300_000) + "\"}").getBytes(StandardCharsets.UTF_8)
                : body.getBytes(StandardCharsets.UTF_8);
        String type = contentType == null ? "" : "Content-Type: " + contentType + "\r\n";
        write(socket, status, extra + type, status == 204 ? new byte[0] : answer);
    }

    private static void write(Socket socket, int answer, String extraHeaders, byte[] content) throws IOException {
        OutputStream out = socket.getOutputStream();
        out.write(("HTTP/1.1 " + answer + " Answer\r\n" + extraHeaders + "Content-Length: " + content.length
                + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
        out.write(content);
        out.flush();
    }

    /** One line of the request, without its end; an end of the stream is an empty line. */
    private static String line(InputStream in) throws IOException {
        StringBuilder text = new StringBuilder();
        for (int next = in.read(); next >= 0 && next != '\n'; next = in.read()) {
            if (next != '\r') {
                text.append((char) next);
            }
        }
        return text.toString();
    }

    @Override
    public void close() {
        try {
            server.close();
        } catch (IOException ignored) {
            // Nothing more can be done with a socket that will not close.
        }
    }

    // ---- what a service does with a call, written independently of the platform's code ----

    /**
     * Verifies a call the way the guide says: the time is inside the tolerance, and one of the {@code v1=} parts of the
     * signature header is the HMAC-SHA256, in hexadecimal, of {@code <timestamp>.<body>} made with the secret.
     */
    public static boolean verify(Received call, String secret, long toleranceSeconds) {
        String signature = call.header("Platform-Signature");
        String timestamp = call.header("Platform-Timestamp");
        if (signature == null || timestamp == null) {
            return false;
        }
        long sent = Long.parseLong(timestamp);
        if (Math.abs(Instant.now().getEpochSecond() - sent) > toleranceSeconds) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((timestamp + ".").getBytes(StandardCharsets.US_ASCII));
            String expected = java.util.HexFormat.of().formatHex(mac.doFinal(call.body()));
            for (String part : signature.split(" ")) {
                if (part.equals("v1=" + expected)) {
                    return true;
                }
            }
            return false;
        } catch (NoSuchAlgorithmException | InvalidKeyException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
