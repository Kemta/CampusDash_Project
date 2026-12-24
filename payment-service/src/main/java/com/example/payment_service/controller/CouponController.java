package com.example.payment_service.controller;

import com.example.campusdashcommon.RequiresRole;
import com.example.campusdashcommon.Role;
import com.example.payment_service.dto.CouponContracts.CouponCheck;
import com.example.payment_service.dto.CouponContracts.CouponRequest;
import com.example.payment_service.model.Coupon;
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

    @RequiresRole(Role.ADMIN)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Coupon create(
            @Valid @RequestBody CouponRequest body) {
        return couponService.create(body);
    }

    @RequiresRole(Role.ADMIN)
    @GetMapping
    public List<Coupon> list() {
        return couponService.list();
    }

    @RequiresRole(Role.ADMIN)
    @PatchMapping("/{code}/activate")
    public Coupon activate(
            @PathVariable("code") String code) {
        return couponService.activate(code);
    }

    @RequiresRole(Role.ADMIN)
    @PatchMapping("/{code}/expire")
    public Coupon expire(
            @PathVariable("code") String code) {
        return couponService.expire(code);
    }

    /** Anyone can check a code (FR-21). */
    @GetMapping("/{code}/validate")
    public CouponCheck validate(@PathVariable("code") String code) {
        return couponService.check(code);
    }
}