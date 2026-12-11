package com.cevicheria.platform.controller;

import com.cevicheria.platform.dto.*;
import com.cevicheria.platform.security.UsersAccessService;
import com.cevicheria.platform.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AuthController
{
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final AuthService authService;
    private final UsersAccessService access;

    @PostMapping("/token")
    public LoginResponse login(@RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping({"/auth/logout", "/auth/logout-all"})
    public ResponseEntity<Void> logout() {
        authService.logout();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/auth/me")
    public AuthUserResponse me() {
        return authService.me();
    }

    /** El empleado de la sesión: sus pedidos, turnos y cobros se proponen a su nombre. */
    @GetMapping("/auth/employee")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.Map<String, Long> employee(@RequestParam Long businessId) {
        return java.util.Collections.singletonMap("employeeId", access.currentEmployeeId(businessId));
    }

    @GetMapping("/auth/consent")
    public boolean consent() {
        return jdbc.queryForObject("select count(*) from user_terms_acceptance where user_id = ? and version = ?", Integer.class,
                access.currentUserId(), "2026-12-02") > 0;
    }

    @PostMapping("/auth/consent")
    public void accept(@RequestParam String version) {
        if (!"2026-12-02".equals(version)) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        jdbc.update("insert into user_terms_acceptance (user_id, version) values (?, ?) on duplicate key update version = values(version)",
                access.currentUserId(), version);
    }

    @GetMapping("/auth/access")
    public ResponseEntity<Void> access(@RequestParam Long businessId,
                                       @RequestParam(required = false) Long branchId,
                                       @RequestParam String permission) {
        if (branchId == null) access.requireBusinessPermission(businessId, permission);
        else access.requireBranchPermission(businessId, branchId, permission);
        return ResponseEntity.noContent().build();
    }
}
