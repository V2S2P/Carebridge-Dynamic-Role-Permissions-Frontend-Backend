package com.carebridge.routes;

import com.carebridge.controllers.impl.ChatRoomController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class ChatRoomRoutes {
    private final ChatRoomController controller = new ChatRoomController();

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
