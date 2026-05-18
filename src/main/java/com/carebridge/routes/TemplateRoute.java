package com.carebridge.routes;

import com.carebridge.controllers.impl.TemplateController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class TemplateRoute {
    private final TemplateController controller = new TemplateController();

    public EndpointGroup getRoutes() {
        return () -> {
            get("/", controller::readAll);
            post("/", controller::create);
            get("/{id}", controller::read);
            delete("/{id}", controller::delete);
        };
    }
}
