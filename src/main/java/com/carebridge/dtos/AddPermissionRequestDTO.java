package com.carebridge.dtos;

public class AddPermissionRequestDTO {
    private String method;
    private String path;
    private String roleName;

    public AddPermissionRequestDTO() {}

    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }

    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }

    public String getRoleName() { return roleName; }
    public void setRoleName(String roleName) { this.roleName = roleName; }
}
