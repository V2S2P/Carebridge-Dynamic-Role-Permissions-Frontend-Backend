package com.carebridge.routes;

import com.carebridge.controllers.impl.EventController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class EventRoute {
    private final EventController controller = new EventController();

    public EndpointGroup getRoutes() {
        return () -> {
            get("/", controller::readAll);
            get("/upcoming", controller::readUpcoming);
            get("/creator/{userId}", controller::readByCreator);
            get("/{id}", controller::read);
            post("/", controller::create);
            put("/{id}", controller::update);
            delete("/{id}", controller::delete);
            post("/{id}/mark-seen", controller::markSeen);
            delete("/{id}/mark-seen", controller::unmarkSeen);
        };
    }
}
