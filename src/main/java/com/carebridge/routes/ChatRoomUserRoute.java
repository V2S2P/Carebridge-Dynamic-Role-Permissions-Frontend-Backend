package com.carebridge.routes;

import com.carebridge.controllers.impl.ChatRoomUserController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class ChatRoomUserRoute {

    private final ChatRoomUserController controller = new ChatRoomUserController();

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
