package org.example.clinic.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.userdetails.UserDetails;
import org.example.clinic.entity.Role;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;

public final class ClinicPrincipal implements UserDetails, CredentialsContainer {
    private static final long serialVersionUID = 1L;

    private final Integer id;
    private final String username;
    private String password;
    private final List<GrantedAuthority> authorities;

    public ClinicPrincipal(Integer id, String username, String password,
                           Collection<? extends GrantedAuthority> authorities) {
        this.id = id;
        this.username = username;
        this.password = password;
        LinkedHashSet<GrantedAuthority> expandedAuthorities = new LinkedHashSet<>(authorities);
        for (GrantedAuthority authority : authorities) {
            String value = authority.getAuthority();
            if (value != null && value.startsWith("ROLE_")) {
                try {
                    Role role = Role.valueOf(value.substring("ROLE_".length()));
                    RolePermissions.forRole(role).stream()
                            .map(permission -> new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                    "PERM_" + permission.name()))
                            .forEach(expandedAuthorities::add);
                } catch (IllegalArgumentException ignored) {
                    // Preserve unrelated role authorities without granting permissions.
                }
            }
        }
        this.authorities = List.copyOf(expandedAuthorities);
    }

    public Integer getId() {
        return id;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public void eraseCredentials() {
        password = null;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}
