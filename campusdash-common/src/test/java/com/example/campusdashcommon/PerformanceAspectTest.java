package com.example.campusdashcommon;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.stereotype.Service;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PerformanceAspectTest {

    @Service
    public static class SampleService {

        public String slow() throws InterruptedException {
            Thread.sleep(80);
            return "done";
        }

        public String fast() {
            return "ok";
        }

        public void fail() {
            throw new IllegalStateException("boom");
        }
    }

    private Logger aspectLogger;
    private ListAppender<ILoggingEvent> appender;
    private SampleService proxy;

    @BeforeEach
    void setUp() {
        PerformanceAspect aspect = new PerformanceAspect();
        ReflectionTestUtils.setField(aspect, "slowThresholdMs", 50L);

        AspectJProxyFactory factory = new AspectJProxyFactory(new SampleService());
        factory.setProxyTargetClass(true);
        factory.addAspect(aspect);
        proxy = factory.getProxy();

        aspectLogger = (Logger) LoggerFactory.getLogger(PerformanceAspect.class);
        appender = new ListAppender<>();
        appender.start();
        aspectLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        aspectLogger.detachAppender(appender);
    }

    @Test
    void slowCallIsFlaggedWithWarning() throws Exception {
        assertThat(proxy.slow()).isEqualTo("done");

        assertThat(appender.list)
                .anyMatch(event -> event.getLevel().toString().equals("WARN")
                        && event.getFormattedMessage().contains("SLOW CALL"));
    }

    @Test
    void fastCallIsNotFlagged() {
        assertThat(proxy.fast()).isEqualTo("ok");

        assertThat(appender.list)
                .noneMatch(event -> event.getFormattedMessage().contains("SLOW CALL"));
    }

    @Test
    void exceptionsStillReachTheCaller() {
        assertThatThrownBy(() -> proxy.fail())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("boom");
    }
}