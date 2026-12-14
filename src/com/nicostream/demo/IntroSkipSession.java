package com.nicostream.demo;

import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** One optional, cancellable lookup per playback and real video duration. */
final class IntroSkipSession implements AutoCloseable {
    private final JSONObject source;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile HttpURLConnection connection;
    private volatile boolean closed;
    private Future<?> pending;
    private long revision, requestedDuration;
    private List<IntroTimestamps.Segment> segments = Collections.emptyList();

    IntroSkipSession(JSONObject source) {
        JSONObject snapshot = null;
        try { if (source != null) snapshot = new JSONObject(source.toString()); }
        catch (Exception ignored) {}
        this.source = snapshot;
    }

    IntroTimestamps.Segment update(long positionMs, long durationMs, boolean canSeek) {
        if (closed) return null;
        String query = canSeek ? IntroTimestamps.query(source, durationMs) : null;
        if (query == null) {
            if (requestedDuration != 0) cancelRequest();
            return null;
        }
        if (requestedDuration != durationMs) {
            cancelRequest();
            requestedDuration = durationMs;
            final long token = revision;
            pending = worker.submit(() -> {
                List<IntroTimestamps.Segment> loaded = fetch(query, durationMs);
                main.post(() -> {
                    if (!closed && revision == token) segments = loaded;
                });
            });
        }
        return IntroTimestamps.active(segments, positionMs, durationMs);
    }

    private List<IntroTimestamps.Segment> fetch(String query, long durationMs) {
        HttpURLConnection request = null;
        try {
            request = (HttpURLConnection)new URL("https://api.theintrodb.org/v4/media?" + query).openConnection();
            connection = request;
            if (closed || Thread.currentThread().isInterrupted()) return Collections.emptyList();
            request.setConnectTimeout(4000);
            request.setReadTimeout(5000);
            request.setInstanceFollowRedirects(false);
            request.setRequestProperty("Accept", "application/json");
            request.setRequestProperty("User-Agent", "NicoFlix-Android/" + BuildConfig.VERSION_NAME);
            if (request.getResponseCode() != 200) return Collections.emptyList();
            try (InputStream input = request.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (closed || Thread.currentThread().isInterrupted() || output.size() + count > 262144) return Collections.emptyList();
                    output.write(buffer, 0, count);
                }
                return IntroTimestamps.parse(new JSONObject(output.toString("UTF-8")), source, durationMs);
            }
        } catch (Exception ignored) {
            return Collections.emptyList();
        } finally {
            if (request != null) request.disconnect();
            if (connection == request) connection = null;
        }
    }

    private void cancelRequest() {
        revision++;
        requestedDuration = 0;
        segments = Collections.emptyList();
        if (pending != null) pending.cancel(true);
        HttpURLConnection request = connection;
        if (request != null) request.disconnect();
    }

    @Override public void close() {
        closed = true;
        cancelRequest();
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}
