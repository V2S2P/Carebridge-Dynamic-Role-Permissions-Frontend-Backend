package com.carebridge.entities;

import io.javalin.security.RouteRole;

public class DynamicRole implements RouteRole {

    private final String name;

    public DynamicRole(String name) {
        this.name = name.toUpperCase();
    }

    public String getName() {
        return name;
    }

    @Override
    public String toString() {
        return name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DynamicRole other)) return false;
        return name.equalsIgnoreCase(other.name);
    }

    @Override
    public int hashCode() {
        return name.toUpperCase().hashCode();
    }
}
