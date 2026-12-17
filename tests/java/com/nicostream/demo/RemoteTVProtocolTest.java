package com.nicostream.demo;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RemoteTVProtocolTest {
    JSONObject episode()throws Exception{return new JSONObject().put("titleID",12).put("episodeID",24).put("title","Episode").put("path","/it/watch/12?e=24").put("seriesPath","/it/titles/12-series").put("season",2).put("episode",3);}
    @Test public void acceptsOnlyPublicMatchingCatalogIdentity()throws Exception{
        assertTrue(RemoteTVProtocol.validSelection(episode()));
        assertFalse(RemoteTVProtocol.validSelection(episode().put("path","https://host/private.m3u8")));
        assertFalse(RemoteTVProtocol.validSelection(episode().put("path","/it/watch/13?e=24")));
        assertFalse(RemoteTVProtocol.validSelection(episode().put("path","/it/watch/12?e=24&token=secret")));
        assertFalse(RemoteTVProtocol.validSelection(episode().put("seriesPath","/it/titles/99-other")));
        assertTrue(RemoteTVProtocol.validSelection(episode().put("startAt",2580).put("duration",3600)));
        assertFalse(RemoteTVProtocol.validSelection(episode().put("startAt",-1)));
        assertFalse(RemoteTVProtocol.validSelection(episode().put("duration",0)));
    }
    @Test public void hmacBindsRequestIdentityAndName()throws Exception{
        String key=RemoteTVProtocol.secret(),message=RemoteTVProtocol.id()+RemoteTVProtocol.id()+"Test iPhone";
        assertTrue(RemoteTVProtocol.verifies(RemoteTVProtocol.proof(key,message),key,message));
        assertFalse(RemoteTVProtocol.verifies(RemoteTVProtocol.proof(key,message),key,message+"changed"));
        assertFalse(RemoteTVProtocol.verifies(RemoteTVProtocol.proof(key,message),RemoteTVProtocol.secret(),message));
        assertNull(RemoteTVProtocol.key("invalid"));
    }
    @Test public void deduplicatesCommandsWithinBoundedWindow(){
        RemoteTVProtocol.Recent recent=new RemoteTVProtocol.Recent();String first=RemoteTVProtocol.id();assertTrue(recent.accept(first));assertFalse(recent.accept(first));assertFalse(recent.accept("bad-id"));
        for(int i=0;i<300;i++)assertTrue(recent.accept(RemoteTVProtocol.id()));assertEquals(256,recent.ids.size());
    }
}
