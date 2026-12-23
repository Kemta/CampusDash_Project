package com.example.payment_service.controller;

import com.example.payment_service.dto.CouponContracts.CouponCheck;
import com.example.payment_service.dto.CouponContracts.CouponRequest;
import com.example.payment_service.model.Coupon;
import com.example.payment_service.security.Actor;
import com.example.payment_service.security.Role;
import com.example.payment_service.service.CouponService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/coupons")
public class CouponController {

    private final CouponService couponService;

    public CouponController(CouponService couponService) {
        this.couponService = couponService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Coupon create(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @Valid @RequestBody CouponRequest body) {
        Actor.of(userId, role).requireRole(Role.ADMIN);
        return couponService.create(body);
    }

    @GetMapping
    public List<Coupon> list(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role) {
        Actor.of(userId, role).requireRole(Role.ADMIN);
        return couponService.list();
    }

    @PatchMapping("/{code}/activate")
    public Coupon activate(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @PathVariable("code") String code) {
        Actor.of(userId, role).requireRole(Role.ADMIN);
        return couponService.activate(code);
    }

    @PatchMapping("/{code}/expire")
    public Coupon expire(
            @RequestHeader("X-User-Id") Long userId,
            @RequestHeader("X-Role") String role,
            @PathVariable("code") String code) {
        Actor.of(userId, role).requireRole(Role.ADMIN);
        return couponService.expire(code);
    }

    /** Anyone can check a code (FR-21). */
    @GetMapping("/{code}/validate")
    public CouponCheck validate(@PathVariable("code") String code) {
        return couponService.check(code);
    }
}