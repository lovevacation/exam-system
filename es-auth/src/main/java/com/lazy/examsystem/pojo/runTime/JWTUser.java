package com.lazy.examsystem.pojo.runTime;

import lombok.Builder;
import lombok.Data;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

//username实际是accountId
@Data
@Builder
public class JWTUser implements UserDetails {
    String username;
    String password;
    Long jwtVersion;
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of();
    }
}
