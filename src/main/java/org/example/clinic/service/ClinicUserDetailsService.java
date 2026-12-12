package org.example.clinic.service;

import org.example.clinic.dao.UserDao;
import org.example.clinic.entity.User;
import org.example.clinic.security.ClinicPrincipal;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;

/**
 * Spring Security UserDetailsService — loads user by email.
 * This bridges the DAO layer to Spring Security's authentication pipeline.
 */
@Service
public class ClinicUserDetailsService implements UserDetailsService {

    private final UserDao userDao;

    public ClinicUserDetailsService(UserDao userDao) {
        this.userDao = userDao;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        User user = userDao.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + email));

        return new ClinicPrincipal(
                user.getId(),
                user.getEmail(),
                user.getPassword(),
                getAuthorities(user)
        );
    }

    private Collection<? extends GrantedAuthority> getAuthorities(User user) {
        return List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name()));
    }
}
