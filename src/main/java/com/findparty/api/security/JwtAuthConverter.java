package com.findparty.api.security;

import java.util.List;
import java.util.UUID;

import com.findparty.api.model.user.Role;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/** Converte o JWT validado em um Authentication cujo principal é o {@link AuthenticatedUser}. */
@Component
public class JwtAuthConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Role role = Role.valueOf(jwt.getClaimAsString(JwtTokenService.CLAIM_ROLE));
        AuthenticatedUser principal = new AuthenticatedUser(
                UUID.fromString(jwt.getSubject()),
                jwt.getClaimAsString(JwtTokenService.CLAIM_USERNAME),
                role);
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
        return UsernamePasswordAuthenticationToken.authenticated(principal, jwt, authorities);
    }
}
