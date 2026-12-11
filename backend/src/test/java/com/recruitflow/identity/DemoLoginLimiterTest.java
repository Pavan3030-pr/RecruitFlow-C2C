package com.recruitflow.identity;

import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import static org.assertj.core.api.Assertions.assertThat;

class DemoLoginLimiterTest {
    @Test void capsConcurrentCreatesAndResetsNextMinute(){
        var now=new AtomicReference<>(Instant.parse("2026-12-11T00:00:00Z"));
        Clock clock=new Clock(){
            public ZoneId getZone(){return ZoneOffset.UTC;}
            public Clock withZone(ZoneId zone){return this;}
            public Instant instant(){return now.get();}
        };
        var limiter=new DemoLoginLimiter(clock,30);
        assertThat(IntStream.range(0,100).parallel().filter(i->limiter.tryAcquire()).count()).isEqualTo(30);
        assertThat(limiter.tryAcquire()).isFalse();
        now.set(now.get().plusSeconds(60));
        assertThat(limiter.tryAcquire()).isTrue();
    }
}
