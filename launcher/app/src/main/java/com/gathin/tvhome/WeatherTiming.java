package com.gathin.tvhome;

/** Deadlines are anchored to received data, never to opening or repainting a screen. */
final class WeatherTiming {
    static final long INTERVAL_MS=15*60*1000L;
    static final long RETRY_MS=60*1000L;
    static boolean fresh(long now,long fetchedAt){return fetchedAt>0&&now>=fetchedAt&&now-fetchedAt<INTERVAL_MS;}
    static long next(long now,long fetchedAt,long failedAt){
        if(fresh(now,fetchedAt))return fetchedAt+INTERVAL_MS;
        if(failedAt>0&&now>=failedAt&&now-failedAt<RETRY_MS)return failedAt+RETRY_MS;
        return now;
    }
}
