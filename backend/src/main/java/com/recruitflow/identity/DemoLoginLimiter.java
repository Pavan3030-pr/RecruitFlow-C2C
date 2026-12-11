package com.recruitflow.identity;

import org.springframework.stereotype.Component;
import java.time.Clock;

/** Bounded process-local guard for synthetic workspace creation. A distributed limiter is
 * required before public multi-instance deployment. Existing sessions are not counted. */
@Component
public final class DemoLoginLimiter {
    private final Clock clock;
    private final int capacity;
    private long window = Long.MIN_VALUE;
    private int used;
    public DemoLoginLimiter(){this(Clock.systemUTC(),30);}
    DemoLoginLimiter(Clock clock,int capacity){this.clock=clock;this.capacity=capacity;}
    synchronized boolean tryAcquire(){
        long minute=Math.floorDiv(clock.instant().getEpochSecond(),60);
        if(minute!=window){window=minute;used=0;}
        if(used>=capacity)return false;
        used++;
        return true;
    }
}
