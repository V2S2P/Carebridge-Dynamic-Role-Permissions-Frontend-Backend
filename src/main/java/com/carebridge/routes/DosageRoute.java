package com.carebridge.routes;

import com.carebridge.controllers.impl.DosageController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class DosageRoute {
    private final DosageController controller = new DosageController();

    public EndpointGroup getRoutes() {
        return () -> {
            post("/", controller::create);
            put("/{id}", controller::update);
            delete("/{id}", controller::delete);
            get("/{residentId}/dosages", controller::readAllByResident);
        };
    }
}
