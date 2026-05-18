package com.carebridge.routes;

import com.carebridge.controllers.security.SecurityController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class SecurityRoutes {
    private static final SecurityController security = SecurityController.getInstance();

    public static EndpointGroup getSecurityRoutes() {
        return () -> {
            path("/auth", () -> {
                get("/healthcheck",      security::healthCheck);
                get("/me/permissions",   security.getMyPermissions());
                post("/login",           security.login());
                post("/register",        security.register());
                post("/user/addrole",    security.addRole());
                put("/{id}/role",        security.changeRole());
                put("/role/{id}",        security.changeRole());
                path("/2fa", () -> {
                    get("/setup",    security.totpSetup());
                    post("/confirm", security.totpConfirm());
                    post("/verify",  security.totpVerify());
                });
            });
        };
    }
}
