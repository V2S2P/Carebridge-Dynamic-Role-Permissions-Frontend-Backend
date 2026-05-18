package com.carebridge.routes;

import com.carebridge.controllers.impl.UserController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class UserRoute {
    private final UserController controller = new UserController();

    public EndpointGroup getRoutes() {
        return () -> {
            get("/careworkers", controller::readAllCareWorkers);
            get("/", controller::readAll);
            get("/{id}", controller::read);
            post("/", controller::create);
            put("/{id}", controller::update);
            delete("/{id}", controller::delete);
            post("/{id}/link-residents", controller::linkResidents);
            get("/by-email/{email}", controller::readByEmail);
        };
    }
}
