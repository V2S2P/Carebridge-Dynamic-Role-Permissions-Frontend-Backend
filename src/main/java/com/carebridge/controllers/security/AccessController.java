package com.carebridge.controllers.security;

import com.carebridge.dtos.JwtUserDTO;
import com.carebridge.services.PermissionService;
import io.javalin.http.Context;
import io.javalin.http.ForbiddenResponse;
import io.javalin.http.UnauthorizedResponse;

import java.util.Set;

public class AccessController implements IAccessController {

    private final SecurityController securityController = SecurityController.getInstance();
    private final PermissionService permissionService = PermissionService.getInstance();

    @Override
    public void accessHandler(Context ctx) {
        if ("OPTIONS".equalsIgnoreCase(ctx.method().toString())) return;

        String method = ctx.method().toString().toUpperCase();
        String path = ctx.matchedPath();

        Set<String> allowed = permissionService.getRolesFor(method, path);

        // No DB entry for this endpoint → deny (fail-safe)
        if (allowed == null) {
            throw new UnauthorizedResponse("No permissions configured for: " + method + " " + path);
        }

        // Public endpoint
        if (allowed.contains("ANYONE")) return;

        // Verify JWT
        String header = ctx.header("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new UnauthorizedResponse("Authorization header missing or malformed");
        }

        JwtUserDTO user;
        try {
            user = securityController.verifyToken(header.substring("Bearer ".length()));
            ctx.attribute("user", user);
        } catch (Exception e) {
            throw new UnauthorizedResponse("Invalid or expired token");
        }

        // Check role
        boolean ok = user.getRoles().stream()
                .map(String::toUpperCase)
                .anyMatch(allowed::contains);

        if (!ok) {
            throw new ForbiddenResponse("Forbidden. Required roles: " + allowed);
        }
    }
}
