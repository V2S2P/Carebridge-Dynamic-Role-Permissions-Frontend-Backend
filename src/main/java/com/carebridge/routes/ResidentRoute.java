package com.carebridge.routes;

import com.carebridge.controllers.impl.ResidentController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class ResidentRoute {

    private final ResidentController controller = new ResidentController();

    public EndpointGroup getRoutes() {
        return () -> {
            get("/", controller::readAll);
            post("/create", controller::create);
            put("/{id}", controller::update);
            delete("/{id}", controller::delete);
            get("/{id}", controller::read);
            put("/deactivate/{id}", controller::deactivate);
            get("/sorted", controller::getAllSorted);
        };
    }
}
