package com.example.restaurant_service.controller;

import com.example.restaurant_service.dto.Contracts.*;
import com.example.restaurant_service.service.MenuService;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/menu")
public class MenuController {

    private final MenuService menuService;

    public MenuController(MenuService menuService) {
        this.menuService = menuService;
    }

    @PostMapping("/validate")
    public MenuValidationResponse validate(@RequestBody MenuValidationRequest request) {
        return menuService.validate(request);
    }
}