package io.relay.core.source;

import io.relay.core.pipeline.NodeDef;
import io.relay.core.step.Cfg;
import io.relay.core.util.Http;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Polls an RSS 2.0 feed. A process-local seen-set keeps repeat polls from spamming
 * the journal; the engine's persistent idempotency store catches re-delivery across
 * restarts. Polling is read-only, so it is exempt from the loopback guard.
 */
public class RssPollSource implements Source {

    private final String url;
    private final long everyMs;
    private final Set<String> seenThisProcess = Collections.synchronizedSet(new LinkedHashSet<>());
    private volatile boolean running;
    private Thread thread;

    public RssPollSource(NodeDef def) {
        this.url = Cfg.req(def, "url");
        this.everyMs = Cfg.duration(Cfg.str(def, "every", "60s"), 60_000);
    }

    @Override
    public void start(SourceListener listener) {
        running = true;
        thread = Thread.ofVirtual().name("relay-src-rss:" + url).start(() -> loop(listener));
    }

    private void loop(SourceListener listener) {
        while (running) {
            try {
                pollOnce(listener);
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                System.err.println("[relay] RSS poll failed for " + url + ": " + e.getMessage());
            }
            try {
                Thread.sleep(everyMs);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void pollOnce(SourceListener listener) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/rss+xml, application/xml, text/xml")
                .GET()
                .build();
        HttpResponse<String> resp = Http.CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() >= 400) {
            throw new IllegalStateException("HTTP " + resp.statusCode());
        }
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document doc = dbf.newDocumentBuilder()
                .parse(new ByteArrayInputStream(resp.body().getBytes(StandardCharsets.UTF_8)));
        NodeList items = doc.getElementsByTagName("item");
        for (int i = items.getLength() - 1; i >= 0; i--) {
            Element item = (Element) items.item(i);
            String title = text(item, "title");
            String link = text(item, "link");
            String guid = text(item, "guid");
            String key = guid != null ? guid : (link != null ? link : String.valueOf(title));
            if (!seenThisProcess.add(key)) {
                continue;
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("title", title);
            payload.put("link", link);
            payload.put("guid", guid);
            payload.put("pubDate", text(item, "pubDate"));
            payload.put("description", text(item, "description"));
            payload.put("feed", url);
            listener.emit(payload, "rss:" + key);
        }
    }

    private static String text(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return null;
        }
        String t = list.item(0).getTextContent();
        return t == null || t.isBlank() ? null : t.trim();
    }

    @Override
    public void close() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }
}
