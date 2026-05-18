package com.carebridge.routes;

import com.carebridge.controllers.impl.EventTypeController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class EventTypeRoute {
    private final EventTypeController controller = new EventTypeController();

    public EndpointGroup getRoutes() {
        return () -> {
            get("/", controller::readAll);
            get("/{id}", controller::read);
            post("/", controller::create);
            put("/{id}", controller::update);
            delete("/{id}", controller::delete);
        };
    }
}
