package com.example.campusdashcommon;

import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Order(10)
public class AuditAspect {

    public record Event(
            Long orderId,
            Long actorId,
            String action,
            String oldValue,
            String newValue
    ) {
    }

    public interface Sink {

        void save(Event event);
    }

    private final ObjectProvider<Sink> sinkProvider;

    public AuditAspect(
            ObjectProvider<Sink> sinkProvider
    ) {
        this.sinkProvider = sinkProvider;
    }

    @AfterReturning(
            pointcut =
                    "@annotation(com.example.campusdashcommon.Audited)",
            returning = "event",
            argNames = "event"
    )
    public void recordAudit(Event event) {

        if (event != null) {

            Sink sink = sinkProvider.getObject();

            sink.save(event);
        }
    }
}
