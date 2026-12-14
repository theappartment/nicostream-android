package com.nicostream.demo;

import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class IntroTimestampsTest {
    private JSONObject episode() throws Exception {
        JSONObject props = new JSONObject("{title:{id:12711,name:'Dexter: Resurrection',type:tv,"
                + "tmdb_id:259909,imdb_id:tt33043892},loadedSeason:{number:1,episodes:["
                + "{id:93076,number:6,name:'Gatti e topi',duration:57}]}}");
        return StreamingCommunityCatalog.episodes(props, "https://streamingcommunity.example").getJSONObject(0);
    }

    private JSONObject dexter() throws Exception {
        return new JSONObject("{tvdb_id:452595,type:tv,season:1,episode:6,group_duration_ms:3364000,"
                + "intro:[{start_ms:11000,end_ms:112000}],"
                + "recap:[{start_ms:0,end_ms:111000}],"
                + "credits:[{start_ms:3282000,end_ms:null}]}");
    }

    @Test public void queryUsesVerifiedExternalIDAndActualDuration() throws Exception {
        JSONObject source = episode();
        String query = IntroTimestamps.query(source, 3429134);
        assertEquals("tmdb_id=259909&season=1&episode=6&mapping=official&duration_ms=3429134&details=true", query);
        assertFalse(query.contains("12711"));
        assertFalse(query.contains("93076"));
        assertFalse(query.contains("merge_unknown=false"));
        assertEquals("Dexter: Resurrection", source.getString("seriesTitle"));
    }

    @Test public void identityRequiresCorrectSeriesAndNeverUsesProviderID() throws Exception {
        assertNull(IntroTimestamps.verifiedIdentity(new JSONObject("{id:12711,type:tv}"),12711));
        assertNull(IntroTimestamps.verifiedIdentity(new JSONObject("{id:42,type:tv,tmdb_id:259909}"),12711));
        assertNull(IntroTimestamps.verifiedIdentity(new JSONObject("{id:12711,type:movie,tmdb_id:259909}"),12711));
        assertNull(IntroTimestamps.verifiedIdentity(new JSONObject("{id:12711,type:tv,tmdb_id:true,imdb_id:invalid}"),12711));
        JSONObject identity = IntroTimestamps.verifiedIdentity(
                new JSONObject("{id:12711,type:tv,tvdb_id:'452595',tmdb_id:259909}"),12711);
        JSONObject source = episode().put("introIdentity",identity);
        assertTrue(IntroTimestamps.query(source,3429134).startsWith("tvdb_id=452595&"));
    }

    @Test public void nestedIMDbAndSpecialSeasonAreSupported() throws Exception {
        JSONObject identity = IntroTimestamps.verifiedIdentity(
                new JSONObject("{id:12711,type:tv,external_ids:{imdb_id:tt33043892}}"),12711);
        JSONObject source = episode().put("introIdentity",identity).put("seasonNumber",0);
        assertTrue(IntroTimestamps.query(source,3429134).startsWith("imdb_id=tt33043892&season=0&"));
    }

    @Test public void missingMetadataLiveAndUnknownDurationCannotRequest() throws Exception {
        assertNull(IntroTimestamps.query(episode(),0));
        assertNull(IntroTimestamps.query(episode(),-9223372036854775807L));
        assertNull(IntroTimestamps.query(episode(),21600001));
        assertNull(IntroTimestamps.query(episode().put("isLive",true),3429134));
        assertNull(IntroTimestamps.query(episode().put("scAction","title"),3429134));
        assertNull(IntroTimestamps.query(episode().put("scEpisodeId",0),3429134));
        JSONObject source = episode();
        source.remove("seasonNumber");
        assertNull(IntroTimestamps.query(source,3429134));
        source = episode();
        source.remove("introIdentity");
        assertNull(IntroTimestamps.query(source,3429134));
        assertNull(IntroTimestamps.query(episode().put("scTitleId",42),3429134));
    }

    @Test public void actualDexterReleaseMismatchKeepsRecapIntroAndCredits() throws Exception {
        List<IntroTimestamps.Segment> segments = IntroTimestamps.parse(dexter(),episode(),3429134);
        assertEquals(3,segments.size());
        assertEquals("recap",segments.get(0).kind);
        assertEquals("intro",segments.get(1).kind);
        assertEquals(3429134,segments.get(2).endMs);
        assertEquals("Salta riepilogo",IntroTimestamps.active(segments,0,3429134).label(false));
        assertEquals("Salta sigla",IntroTimestamps.active(segments,111500,3429134).label(false));
        assertEquals("Vai al prossimo episodio",IntroTimestamps.active(segments,3282000,3429134).label(true));
        assertEquals("Salta titoli di coda",IntroTimestamps.active(segments,3282000,3429134).label(false));
        assertNull(IntroTimestamps.active(segments,112000,3429134));
        assertNull(IntroTimestamps.active(segments,3429134,3429134));
    }

    @Test public void intervalsOutsideActualDurationAndMalformedNumbersAreRejected() throws Exception {
        JSONObject body = new JSONObject("{tvdb_id:452595,type:tv,intro:["
                + "{start_ms:0,end_ms:4000000},{start_ms:-1,end_ms:1000},"
                + "{start_ms:1000,end_ms:1000},{start_ms:'0',end_ms:5000},"
                + "{start_ms:false,end_ms:5000},{start_ms:0.5,end_ms:5000},"
                + "{start_ms:0,end_ms:null}],recap:[{start_ms:0,end_ms:null}],"
                + "credits:[{start_ms:3500000,end_ms:null},{start_ms:null,end_ms:null}]}");
        assertTrue(IntroTimestamps.parse(body,episode(),3429134).isEmpty());
    }

    @Test public void explicitCreditEndPreservesTheFollowingScene() throws Exception {
        JSONObject body = new JSONObject("{tvdb_id:452595,type:tv,credits:[{start_ms:3282000,end_ms:3300000}]}");
        IntroTimestamps.Segment credits = IntroTimestamps.parse(body,episode(),3429134).get(0);
        assertEquals(3300000,credits.endMs);
        assertNull(IntroTimestamps.active(Collections.singletonList(credits),3300000,3429134));
    }

    @Test public void wrongEpisodeMediaTypeAndResponseShapesAreIgnored() throws Exception {
        assertTrue(IntroTimestamps.parse(dexter().put("episode",5),episode(),3429134).isEmpty());
        assertTrue(IntroTimestamps.parse(dexter().put("season",2),episode(),3429134).isEmpty());
        assertTrue(IntroTimestamps.parse(dexter().put("type","movie"),episode(),3429134).isEmpty());
        JSONObject source = episode().put("introIdentity",
                IntroTimestamps.verifiedIdentity(new JSONObject("{id:12711,type:tv,tvdb_id:1}"),12711));
        assertTrue(IntroTimestamps.parse(dexter(),source,3429134).isEmpty());
        assertTrue(IntroTimestamps.parse(new JSONObject("{tvdb_id:452595,type:tv,versions:[{}]}"),episode(),3429134).isEmpty());
        assertTrue(IntroTimestamps.parse(new JSONObject("{tvdb_id:452595,type:tv,episodes:[{}]}"),episode(),3429134).isEmpty());
        assertTrue(IntroTimestamps.parse(dexter().put("group_duration_ms",-1),episode(),3429134).isEmpty());
    }

    @Test public void historyRetainsIdentityCoordinatesAndRealDurationOnResume() throws Exception {
        JSONArray history = PlaybackHistory.update(new JSONArray(),episode(),40000,3429134,false,1);
        JSONObject record = new JSONArray(history.toString()).getJSONObject(0);
        JSONObject source = record.getJSONObject("source");
        assertEquals(259909,source.getJSONObject("introIdentity").getInt("tmdb_id"));
        assertEquals(1,source.getInt("seasonNumber"));
        assertEquals(6,source.getInt("episodeNumber"));
        assertEquals(3429134,record.getLong("duration"));
        assertEquals(3429134,source.getLong("videoDurationMs"));
        assertNotNull(IntroTimestamps.query(source,3429134));
        assertNull(IntroTimestamps.query(source,0));
    }
}
