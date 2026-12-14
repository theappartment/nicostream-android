package com.nicostream.demo;

import org.json.*;
import java.util.*;

/** Public TheIntroDB v4 metadata. Provider IDs never stand in for external series IDs. */
final class IntroTimestamps {
    static final long MAX_DURATION_MS = 21600000;

    static JSONObject verifiedIdentity(JSONObject title, long expectedTitleId) throws JSONException {
        if (title == null || expectedTitleId <= 0 || title.optLong("id") != expectedTitleId
                || !"tv".equals(title.optString("type"))) return null;
        JSONObject external = title.optJSONObject("external_ids");
        JSONObject identity = new JSONObject().put("scTitleId", expectedTitleId);
        for (String key : new String[]{"tvdb_id", "tmdb_id"}) {
            Object value = title.opt(key);
            if ((value == null || value == JSONObject.NULL) && external != null) value = external.opt(key);
            long id = identifier(value, key.equals("tvdb_id") ? 100000000 : 10000000);
            if (id > 0) identity.put(key, id);
        }
        String imdb = title.optString("imdb_id", "");
        if (imdb.isEmpty() && external != null) imdb = external.optString("imdb_id", "");
        if (imdb.matches("tt[0-9]{7,8}")) identity.put("imdb_id", imdb);
        return identity.length() > 1 ? identity : null;
    }

    private static long identifier(Object value, long maximum) {
        if (!(value instanceof String) && !(value instanceof Number)) return 0;
        String text = String.valueOf(value);
        if (!text.matches("[0-9]+")) return 0;
        try {
            long id = Long.parseLong(text);
            return id > 0 && id <= maximum ? id : 0;
        } catch (NumberFormatException ignored) { return 0; }
    }

    static String query(JSONObject source, long durationMs) {
        if (source == null || source.optBoolean("isLive") || !"episode".equals(source.optString("scAction"))
                || source.optLong("scTitleId") <= 0 || source.optLong("scEpisodeId") <= 0
                || !source.has("seasonNumber") || source.optInt("seasonNumber", -1) < 0
                || source.optInt("episodeNumber") <= 0 || durationMs <= 0 || durationMs > MAX_DURATION_MS) return null;
        JSONObject identity = source.optJSONObject("introIdentity");
        if (identity == null || identity.optLong("scTitleId") != source.optLong("scTitleId")) return null;
        String id;
        long tvdb = identifier(identity.opt("tvdb_id"), 100000000);
        long tmdb = identifier(identity.opt("tmdb_id"), 10000000);
        String imdb = identity.optString("imdb_id", "");
        if (tvdb > 0) id = "tvdb_id=" + tvdb;
        else if (tmdb > 0) id = "tmdb_id=" + tmdb;
        else if (imdb.matches("tt[0-9]{7,8}")) id = "imdb_id=" + imdb;
        else return null;
        return id + "&season=" + source.optInt("seasonNumber") + "&episode=" + source.optInt("episodeNumber")
                + "&mapping=official&duration_ms=" + durationMs + "&details=true";
    }

    static final class Segment {
        final String kind;
        final long startMs, endMs;

        Segment(String kind, long startMs, long endMs) {
            this.kind = kind;
            this.startMs = startMs;
            this.endMs = endMs;
        }

        boolean contains(long positionMs, long durationMs) {
            return startMs >= 0 && endMs > startMs && endMs <= durationMs
                    && (endMs < durationMs || kind.equals("credits"))
                    && positionMs >= startMs && positionMs < endMs;
        }

        String label(boolean hasNextEpisode) {
            if (kind.equals("credits")) return hasNextEpisode ? "Vai al prossimo episodio" : "Salta titoli di coda";
            return kind.equals("recap") ? "Salta riepilogo" : "Salta sigla";
        }
    }

    private static Long integer(Object value) {
        if (!(value instanceof Number)) return null;
        double number = ((Number)value).doubleValue();
        if (Double.isNaN(number) || Double.isInfinite(number) || number != Math.rint(number)
                || number < 0 || number > 100000000) return null;
        return ((Number)value).longValue();
    }

    static List<Segment> parse(JSONObject body, JSONObject source, long durationMs) {
        List<Segment> result = new ArrayList<>();
        if (query(source, durationMs) == null || body == null || !"tv".equals(body.optString("type"))) return result;
        Long tvdb = integer(body.opt("tvdb_id"));
        if (tvdb == null || tvdb <= 0) return result;
        JSONObject identity = source.optJSONObject("introIdentity");
        long requestedTvdb = identifier(identity.opt("tvdb_id"), 100000000);
        if (requestedTvdb > 0 && requestedTvdb != tvdb) return result;
        for (String key : new String[]{"season", "episode"}) {
            if (body.has(key) && !body.isNull(key)) {
                Long number = integer(body.opt(key));
                int expected = source.optInt(key.equals("season") ? "seasonNumber" : "episodeNumber");
                if (number == null || number != expected) return result;
            }
        }
        if (body.has("group_duration_ms") && !body.isNull("group_duration_ms")) {
            Long group = integer(body.opt("group_duration_ms"));
            if (group == null || group <= 0 || group > MAX_DURATION_MS) return result;
        }
        // The API selects the closest release using duration_ms. Each returned interval is bounded again.
        for (String kind : new String[]{"intro", "recap", "credits"}) {
            JSONArray rows = body.optJSONArray(kind);
            if (rows == null || rows.length() > 32) continue;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.optJSONObject(i);
                if (row == null || !row.has("start_ms") || !row.has("end_ms")) continue;
                Long start = row.isNull("start_ms") && !kind.equals("credits") ? Long.valueOf(0) : integer(row.opt("start_ms"));
                Long end = row.isNull("end_ms") && kind.equals("credits") ? Long.valueOf(durationMs) : integer(row.opt("end_ms"));
                if (start == null || end == null || start < 0 || end <= start || end > durationMs
                        || (!kind.equals("credits") && end == durationMs) || (kind.equals("credits") && start == 0)) continue;
                result.add(new Segment(kind, start, end));
            }
        }
        Collections.sort(result, Comparator.comparingLong(segment -> segment.startMs));
        return result;
    }

    static Segment active(List<Segment> segments, long positionMs, long durationMs) {
        for (Segment segment : segments) if (segment.contains(positionMs, durationMs)) return segment;
        return null;
    }
}
