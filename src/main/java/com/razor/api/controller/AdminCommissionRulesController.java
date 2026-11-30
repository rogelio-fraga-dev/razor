package com.razor.api.controller;

import com.razor.api.service.CommissionRulesService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Regras de comissão (V61): como o clube paga o barbeiro e se a taxa da maquininha sai da base.
 * Fica sob /api/admin: só o dono (SecurityConfig).
 */
@RestController
@RequestMapping("/api/admin/commission-rules")
@RequiredArgsConstructor
public class AdminCommissionRulesController {

    private final CommissionRulesService rules;

    @GetMapping
    public CommissionRulesService.Rules get() {
        return rules.current();
    }

    @PutMapping
    public ResponseEntity<Object> save(@RequestBody CommissionRulesService.Rules body) {
        try {
            return ResponseEntity.ok(rules.save(body));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
