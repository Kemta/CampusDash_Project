package com.example.order_service.service;

import com.example.campusdashcommon.CurrentUser;
import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.order_service.model.*;
import com.example.order_service.repository.*;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/** Reports and the audit log of the orders, for the admin (FR-32, FR-33). */
@Service
public class OrderReportService {

    private final OrderRepository orders;
    private final AuditLogRepository auditLogs;

    public OrderReportService(
            OrderRepository orders,
            AuditLogRepository auditLogs
    ) {
        this.orders = orders;
        this.auditLogs = auditLogs;
    }

    @RequiresRole(Role.ADMIN)
    public Map<String, Object> getReports(CurrentUser actor) {

        List<Order> allOrders = orders.findAll()
                .stream()
                .filter(order ->
                        order.status !=
                                OrderStatus.PENDING_PAYMENT
                )
                .toList();

        Map<Long, Long> ordersPerRestaurant =
                allOrders.stream()
                        .collect(Collectors.groupingBy(
                                order -> order.restaurantId,
                                TreeMap::new,
                                Collectors.counting()
                        ));

        Map<Integer, Long> ordersPerHour =
                allOrders.stream()
                        .collect(Collectors.groupingBy(
                                order ->
                                        order.createdAt.getHour(),
                                TreeMap::new,
                                Collectors.counting()
                        ));

        BigDecimal revenue = allOrders.stream()
                .filter(order ->
                        order.status != OrderStatus.CANCELLED
                                && order.status !=
                                OrderStatus.REJECTED
                )
                .map(order -> order.total)
                .reduce(
                        BigDecimal.ZERO,
                        BigDecimal::add
                );

        long delivered = allOrders.stream()
                .filter(order ->
                        order.status == OrderStatus.DELIVERED
                )
                .count();

        Map<String, Object> report =
                new LinkedHashMap<>();

        report.put("totalOrders", allOrders.size());
        report.put("deliveredOrders", delivered);
        report.put("ordersPerRestaurant", ordersPerRestaurant);
        report.put("ordersPerHour", ordersPerHour);
        report.put("revenue", revenue);

        return report;
    }

    @RequiresRole(Role.ADMIN)
    public List<AuditLog> getAuditLogs(CurrentUser actor) {

        return auditLogs
                .findAllByOrderByTimestampDesc();
    }

    @RequiresRole(Role.ADMIN)
    public List<AuditLog> getOrderAuditLogs(
            CurrentUser actor,
            Long orderId
    ) {

        return auditLogs
                .findByOrderIdOrderByTimestampAsc(
                        orderId
                );
    }
}
