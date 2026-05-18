package com.carebridge.routes;

import com.carebridge.controllers.impl.MessageController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class MessageRoute {

    private final MessageController controller = new MessageController();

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
