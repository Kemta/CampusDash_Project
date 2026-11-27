package com.example.campusdashcommon;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

@Aspect
@Component
@Order(0)
public class TransactionAspect {

    private final PlatformTransactionManager transactionManager;

    public TransactionAspect(
            PlatformTransactionManager transactionManager
    ) {
        this.transactionManager = transactionManager;
    }

    @Around("@annotation(com.example.campusdashcommon.Atomic)")
    public Object manageTransaction(
            ProceedingJoinPoint joinPoint
    ) throws Throwable {

        TransactionStatus transaction =
                transactionManager.getTransaction(
                        new DefaultTransactionDefinition()
                );

        Object result;

        try {

            result = joinPoint.proceed();

        } catch (Throwable exception) {

            transactionManager.rollback(transaction);

            throw exception;
        }

        transactionManager.commit(transaction);

        return result;
    }
}
