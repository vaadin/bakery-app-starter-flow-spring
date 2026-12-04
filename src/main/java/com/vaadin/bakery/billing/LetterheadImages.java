package com.vaadin.bakery.billing;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The images a letterhead links, fetched for the PDF.
 *
 * The letterhead is markdown, and `![logo](https://...)` in it is a picture
 * on the preview, which the browser fetches. The PDF is written on the server,
 * so the server fetches it, and a server that fetches whatever URL it is given
 * is a server that can be pointed at itself. Hence the limits: https only, a
 * public address only, a short timeout, a size cap, an image type, and no
 * redirects. Anything that fails any of them is left out of the document,
 * never an error: an invoice prints without its logo rather than not at all.
 *
 * A path with no scheme, `icons/icon.png`, is one of the application's own
 * static files: the preview resolves it against the application, and here it
 * is read from the classpath, with no request at all. That is what the seeded
 * letterhead uses, so the default build prints a logo with no network.
 *
 * A fetched image is kept for the life of the application, because the same
 * logo is on every invoice. A failure is not kept, so a logo that was down
 * comes back on the next invoice.
 */
@Component
public class LetterheadImages {

    private static final Logger LOG = LoggerFactory.getLogger(LetterheadImages.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(3);
    private static final int MAX_BYTES = 1024 * 1024;
    private static final Set<String> TYPES = Set.of("image/png", "image/jpeg", "image/gif");
    /** A file under the application's static root: plain folder names and an image extension, no way up. */
    private static final Pattern OWN = Pattern.compile("(?:[A-Za-z0-9_-]+/)*[A-Za-z0-9_-]+\\.(?:png|jpe?g|gif)");

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    private final Map<String, byte[]> fetched = new ConcurrentHashMap<>();

    public Optional<byte[]> fetch(String url) {
        var known = fetched.get(url);
        if (known != null) {
            return Optional.of(known);
        }
        if (OWN.matcher(url).matches()) {
            return own(url);
        }
        try {
            var uri = URI.create(url);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || !isPublic(uri.getHost())) {
                LOG.info("Letterhead image skipped, not a public https address: {}", url);
                return Optional.empty();
            }
            var response = client.send(HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                var type = response.headers().firstValue("content-type").orElse("").split(";")[0].strip();
                if (response.statusCode() != 200 || !TYPES.contains(type)) {
                    LOG.info("Letterhead image skipped, {} {}: {}", response.statusCode(), type, url);
                    return Optional.empty();
                }
                var bytes = body.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) {
                    LOG.info("Letterhead image skipped, over {} bytes: {}", MAX_BYTES, url);
                    return Optional.empty();
                }
                fetched.put(url, bytes);
                return Optional.of(bytes);
            }
        } catch (IOException | IllegalArgumentException failure) {
            LOG.info("Letterhead image skipped, {}: {}", failure.getMessage(), url);
            return Optional.empty();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private Optional<byte[]> own(String path) {
        try (InputStream file = getClass().getResourceAsStream("/META-INF/resources/" + path)) {
            if (file == null) {
                LOG.info("Letterhead image skipped, not a file of the application: {}", path);
                return Optional.empty();
            }
            var bytes = file.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) {
                return Optional.empty();
            }
            fetched.put(path, bytes);
            return Optional.of(bytes);
        } catch (IOException failure) {
            return Optional.empty();
        }
    }

    /** Every address the name resolves to is on the public internet. */
    static boolean isPublic(String host) throws IOException {
        for (var address : InetAddress.getAllByName(host)) {
            if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                    || address.isAnyLocalAddress() || address.isMulticastAddress()
                    || isUniqueLocal(address)) {
                return false;
            }
        }
        return true;
    }

    /** fc00::/7, the IPv6 private range, which Java does not call site local. */
    private static boolean isUniqueLocal(InetAddress address) {
        var raw = address.getAddress();
        return raw.length == 16 && (raw[0] & 0xfe) == 0xfc;
    }
}
