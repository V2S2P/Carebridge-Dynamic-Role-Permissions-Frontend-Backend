package com.carebridge.entities;

import jakarta.persistence.*;

@Entity
@Table(
    name = "endpoint_permissions",
    uniqueConstraints = @UniqueConstraint(name = "uq_ep_method_path_role", columnNames = {"method", "path", "role_id"})
)
public class EndpointPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 10)
    private String method;

    @Column(nullable = false, length = 255)
    private String path;

    @ManyToOne(optional = false)
    @JoinColumn(name = "role_id")
    private RoleEntity role;

    public EndpointPermission() {}

    public EndpointPermission(String method, String path, RoleEntity role) {
        this.method = method.toUpperCase();
        this.path = path;
        this.role = role;
    }

    public Long getId() { return id; }

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method.toUpperCase(); }

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public RoleEntity getRole() { return role; }
    public void setRole(RoleEntity role) { this.role = role; }
}
