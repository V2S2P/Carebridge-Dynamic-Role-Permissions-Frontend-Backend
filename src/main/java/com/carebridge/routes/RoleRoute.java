package com.carebridge.routes;

import com.carebridge.controllers.impl.RoleController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class RoleRoute {

    private final RoleController controller = new RoleController();

    public EndpointGroup getRoutes() {
        return () -> {
            get("/", controller::getAllRoles);
            post("/", controller::createRole);
            delete("/{id}", controller::deleteRole);

            path("/permissions", () -> {
                get("/", controller::getAllPermissions);
                post("/", controller::addPermission);
                delete("/{id}", controller::deletePermission);
            });
        };
    }
}
