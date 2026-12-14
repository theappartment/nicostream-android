package com.nicostream.demo;
import org.junit.Test;
import static org.junit.Assert.*;
public class TogetherSyncTest {
 @Test public void countdownAndLateJoin(){assertEquals(0,TogetherSync.target(0,1000,4000,true,3000,60000),.001);assertEquals(1000,TogetherSync.target(0,1000,4000,true,5000,60000),.001);assertEquals(60000,TogetherSync.target(59000,1000,0,true,3000,60000),.001);}
 @Test public void pausedDoesNotAdvance(){assertEquals(12000,TogetherSync.target(12000,1000,0,false,6000,60000),.001);}
 @Test public void smallDriftUsesRate(){assertEquals(1.025f,TogetherSync.rate(300),.0001);assertEquals(.975f,TogetherSync.rate(-300),.0001);assertEquals(1,TogetherSync.rate(100),.0001);assertFalse(TogetherSync.seek(800));assertTrue(TogetherSync.seek(1100));}
}
