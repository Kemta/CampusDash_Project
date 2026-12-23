package com.example.campusdashcommon;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TransactionAspectTest {

    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final TransactionStatus status = new SimpleTransactionStatus();
    private Writer writer;

    @BeforeEach
    void setUp() {
        when(transactions.getTransaction(any())).thenReturn(status);
        AspectJProxyFactory factory = new AspectJProxyFactory(new Writer());
        factory.setProxyTargetClass(true);
        factory.addAspect(new TransactionAspect(transactions));
        writer = factory.getProxy();
    }

    @Test
    void aSuccessfulMethodIsCommitted() {
        assertThat(writer.save()).isEqualTo("saved");
        verify(transactions).commit(status);
        verify(transactions, never()).rollback(any());
    }

    @Test
    void anyFailureIsRolledBackAndRethrown() {
        assertThatThrownBy(() -> writer.fail()).isInstanceOf(IOException.class).hasMessage("disk full");
        verify(transactions).rollback(status);
        verify(transactions, never()).commit(any());
    }

    @Test
    void methodsWithoutAtomicHaveNoTransaction() {
        writer.plain();
        verifyNoInteractions(transactions);
    }

    public static class Writer {

        @Atomic
        public String save() {
            return "saved";
        }

        @Atomic
        public void fail() throws IOException {
            throw new IOException("disk full"); // checked: also rolled back
        }

        public void plain() {
        }
    }
}
