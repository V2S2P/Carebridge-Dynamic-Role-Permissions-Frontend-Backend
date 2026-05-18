package com.carebridge.routes;

import com.carebridge.controllers.impl.MedicationController;
import io.javalin.apibuilder.EndpointGroup;

import static io.javalin.apibuilder.ApiBuilder.*;

public class MedicationRoute {

    private final MedicationController controller = new MedicationController();

    public EndpointGroup getRoutes() {
        return () -> {
            get("/{chartId}", controller::readAll);
            post("/{chartId}/medications", controller::create);
            get("/{chartId}/medications/{medicationId}", controller::read);
            put("/{chartId}/medications/{medicationId}", controller::update);
            delete("/{chartId}/medications/{medicationId}", controller::delete);
        };
    }
}
