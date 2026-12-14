package com.nicostream.demo;
/** Pure synchronization math, shared semantics with TogetherKit. */
final class TogetherSync {
    static double target(double position,double snapshot,double start,boolean playing,double now,double duration){return Math.min(duration>0?duration:Double.MAX_VALUE,position+(playing?Math.max(0,now-Math.max(snapshot,start)):0));}
    static float rate(double drift){return Math.abs(drift)<=120?1:drift>0?1.025f:.975f;}
    static boolean seek(double drift){return Math.abs(drift)>1000;}
}
