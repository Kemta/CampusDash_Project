package com.example.campusdashcommon;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditAspectTest {

    private final List<AuditAspect.Event> events = new ArrayList<>();
    private final List<AuditRecord> records = new ArrayList<>();
    private Accounts accounts;

    @BeforeEach
    void setUp() {
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        beans.registerSingleton("sink", (AuditAspect.Sink) events::add);
        beans.registerSingleton("actionSink", (AuditAspect.ActionSink) records::add);
        Accounts target = new Accounts();
        beans.registerSingleton("accounts", target);
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAspect(new AuditAspect(beans.getBeanProvider(AuditAspect.Sink.class),
                beans.getBeanProvider(AuditAspect.ActionSink.class), beans));
        accounts = factory.getProxy();

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-User-Id", "1");
        request.addHeader("X-Role", "ADMIN");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void theReturnedEventOfAnOrderChangeIsSaved() {
        accounts.changeStatus();
        assertThat(events).containsExactly(new AuditAspect.Event(5L, 40L, "STATUS_CHANGED", "PLACED", "ACCEPTED"));
        assertThat(records).isEmpty();
    }

    @Test
    void anActionIsRecordedWithWhoWhenOldAndNewValue() {
        accounts.rename(7L, "new", "secret-password");

        assertThat(records).singleElement().satisfies(record -> {
            assertThat(record.getActorId()).isEqualTo(1L);
            assertThat(record.getActorRole()).isEqualTo("ADMIN");
            assertThat(record.getAction()).isEqualTo("RENAMED");
            assertThat(record.getTargetType()).isEqualTo("ACCOUNT");
            assertThat(record.getTargetId()).isEqualTo("7");
            assertThat(record.getOldValue()).isEqualTo("Account[id=7, name=old, password=***]");
            assertThat(record.getNewValue()).isEqualTo("Account[id=7, name=new, password=***]");
            assertThat(record.getOccurredAt()).isNotNull();
        });
    }

    @Test
    void aFailedActionIsNotRecordedAndDoesNotDisturbTheNextOne() {
        assertThatThrownBy(() -> accounts.fail(7L)).hasMessage("not allowed");
        assertThat(records).isEmpty();

        accounts.rename(7L, "new", "x");
        assertThat(records).singleElement().satisfies(record ->
                assertThat(record.getOldValue()).contains("name=old"));
    }

    @Test
    void longValuesAreShortenedToTheColumn() {
        AuditRecord record = new AuditRecord(CurrentUser.current(), "A", "T", "1", null, "x".repeat(5000));
        assertThat(record.getOldValue()).isNull();
        assertThat(record.getNewValue()).hasSize(AuditRecord.MAX_VALUE_LENGTH);
    }

    public record Account(Long id, String name, String password) {
    }

    public static class Accounts {
        private Account stored = new Account(7L, "old", "secret");

        public Account find(Long id) {
            return stored;
        }

        @AuditedAction(action = "RENAMED", target = "ACCOUNT", id = "#id", before = "@accounts.find(#id)")
        public Account rename(Long id, String name, String password) {
            stored = new Account(id, name, password);
            return stored;
        }

        @AuditedAction(action = "FAILED", target = "ACCOUNT", id = "#id", before = "@accounts.find(#id)")
        public void fail(Long id) {
            throw new IllegalStateException("not allowed");
        }

        @Audited
        public AuditAspect.Event changeStatus() {
            return new AuditAspect.Event(5L, 40L, "STATUS_CHANGED", "PLACED", "ACCEPTED");
        }
    }
}
