package com.example.campusdashcommon;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.context.expression.BeanFactoryResolver;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.expression.spel.standard.SpelExpressionParser;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Optional;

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

    /** Where actions marked with {@link AuditedAction} are stored. */
    public interface ActionSink {
        void save(AuditRecord record);
    }

    private final ObjectProvider<Sink> sinkProvider;
    private final ObjectProvider<ActionSink> actionSinkProvider;
    private final BeanFactory beanFactory;

    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final DefaultParameterNameDiscoverer parameterNames =
            new DefaultParameterNameDiscoverer();

    // The old values of the audited actions running in this thread.
    private final ThreadLocal<Deque<Optional<String>>> oldValues =
            ThreadLocal.withInitial(ArrayDeque::new);

    public AuditAspect(
            ObjectProvider<Sink> sinkProvider,
            ObjectProvider<ActionSink> actionSinkProvider,
            BeanFactory beanFactory
    ) {
        this.sinkProvider = sinkProvider;
        this.actionSinkProvider = actionSinkProvider;
        this.beanFactory = beanFactory;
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

    // =========================
    // ADMIN AND SENSITIVE ACTIONS (@AuditedAction)
    // =========================

    @Before(value = "@annotation(audited)", argNames = "joinPoint,audited")
    public void readOldValue(JoinPoint joinPoint, AuditedAction audited) {
        String old = text(evaluate(audited.before(), joinPoint, null));
        oldValues.get().push(Optional.ofNullable(old));
    }

    @AfterReturning(
            pointcut = "@annotation(audited)",
            returning = "result",
            argNames = "joinPoint,audited,result"
    )
    public void recordAction(JoinPoint joinPoint, AuditedAction audited, Object result) {
        String oldValue = takeOldValue();
        Object id = evaluate(audited.id(), joinPoint, result);
        actionSinkProvider.getObject().save(new AuditRecord(
                CurrentUser.current(),
                audited.action(),
                audited.target(),
                id == null ? null : id.toString(),
                oldValue,
                text(evaluate(audited.after(), joinPoint, result))
        ));
    }

    @AfterThrowing(pointcut = "@annotation(audited)", argNames = "audited")
    public void forgetOldValue(AuditedAction audited) {
        takeOldValue(); // the action failed, so there is nothing to record
    }

    private String takeOldValue() {
        Deque<Optional<String>> stack = oldValues.get();
        Optional<String> old = stack.pop();
        if (stack.isEmpty()) {
            oldValues.remove();
        }
        return old.orElse(null);
    }

    private Object evaluate(String expression, JoinPoint joinPoint, Object result) {
        if (expression.isEmpty()) {
            return null;
        }
        MethodBasedEvaluationContext context = new MethodBasedEvaluationContext(
                null,
                ((MethodSignature) joinPoint.getSignature()).getMethod(),
                joinPoint.getArgs(),
                parameterNames
        );
        context.setBeanResolver(new BeanFactoryResolver(beanFactory));
        context.setVariable("result", result);
        return parser.parseExpression(expression).getValue(context);
    }

    // LogFormatter hides passwords and tokens.
    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        return value instanceof String string ? string : LogFormatter.value(null, value);
    }
}
