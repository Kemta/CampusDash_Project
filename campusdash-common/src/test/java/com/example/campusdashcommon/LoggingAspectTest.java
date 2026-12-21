package com.example.campusdashcommon;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.stereotype.Service;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoggingAspectTest {

    private final Logger logger = (Logger) LoggerFactory.getLogger(LoggingAspect.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void captureLog() {
        logger.setLevel(Level.INFO);
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void stopCapture() {
        logger.detachAppender(appender);
    }

    @Test
    void logsEntryWithParametersAndExitWithResult() {
        assertThat(proxy(new AccountService()).greet("Mona", 2)).isEqualTo("Hello Mona");

        assertThat(lines()).containsExactly(
                "--> AccountService.greet(name=Mona, times=2)",
                "<-- AccountService.greet: Hello Mona");
    }

    @Test
    void passwordsAndTokensAreHidden() {
        proxy(new AccountService()).login(new Login("23P0001", "s3cret-pass"));
        proxy(new AccountService()).changePassword("s3cret-pass");

        assertThat(lines()).containsExactly(
                "--> AccountService.login(request=Login[campusId=23P0001, password=***])",
                "<-- AccountService.login: Session[userId=7, token=***]",
                "--> AccountService.changePassword(newPassword=***)",
                "<-- AccountService.changePassword: done");
    }

    @Test
    void exceptionIsLoggedOnOneLineAndPassedOnUnchanged() {
        IllegalStateException failure = new IllegalStateException("bad\ninput");

        assertThatThrownBy(() -> proxy(new AccountService()).fail(failure)).isSameAs(failure);

        assertThat(lines()).last().isEqualTo(
                "<-- AccountService.fail failed: IllegalStateException: bad input");
    }

    @Test
    void objectsAreLoggedByClassNameAndListsBySize() {
        assertThat(LogFormatter.value("user", new AccountService())).isEqualTo("AccountService");
        assertThat(LogFormatter.value("users", List.of(1, 2, 3))).isEqualTo("[3 items]");
        assertThat(LogFormatter.arguments(null, new Object[]{"maybe a password", 5})).isEqualTo("***, 5");
    }

    @Test
    void classesThatAreNotServicesAreNotLogged() {
        proxy(new NotAService()).run();

        assertThat(lines()).isEmpty();
    }

    private List<String> lines() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static <T> T proxy(T target) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.addAspect(new LoggingAspect());
        return factory.getProxy();
    }

    public record Login(String campusId, String password) {
    }

    public record Session(Long userId, String token) {
    }

    @Service
    public static class AccountService {

        public String greet(String name, int times) {
            return "Hello " + name;
        }

        public Session login(Login request) {
            return new Session(7L, "eyJ.secret.token");
        }

        public void changePassword(String newPassword) {
        }

        public void fail(RuntimeException failure) {
            throw failure;
        }
    }

    public static class NotAService {

        public void run() {
        }
    }
}
