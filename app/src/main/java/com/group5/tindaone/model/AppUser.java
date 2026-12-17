package com.group5.tindaone.model;

import com.google.firebase.firestore.DocumentId;
import com.google.firebase.firestore.Exclude;
import com.google.firebase.firestore.PropertyName;

/** users/{uid} */
public class AppUser {
    @DocumentId
    private String uid = "";
    private String name = "";
    private String email = "";
    private String role = "tindera";   // "admin" or "tindera"
    private boolean isActive = true;

    public AppUser() { }

    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }

    @PropertyName("isActive")
    public boolean getIsActive() { return isActive; }
    @PropertyName("isActive")
    public void setIsActive(boolean active) { this.isActive = active; }

    @Exclude
    public boolean isAdmin() { return "admin".equals(role); }
}
