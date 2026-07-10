package com.lazy.examsystem.security.filter;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.common.util.JsonUtils;
import com.lazy.examsystem.pojo.enums.TokenStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JWTUtils jwtUtils;
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {
        String headerToken = request.getHeader("Authorization");
        DecodedJWT jwt = jwtUtils.verifyHeaderToken(headerToken);
        if (jwt == null) {
            filterChain.doFilter(request, response);
            return;
        }
        TokenStatus tokenStatus = jwtUtils.checkJWT(jwt);
        if (tokenStatus != TokenStatus.VALID) {
            RestBean<Integer> restBean = tokenStatus.toRestBean();
            response.setStatus(restBean.code());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(JsonUtils.toJson(restBean));
            return;
        }
        UserDetails userDetails = jwtUtils.getUserDetails(jwt);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        request.setAttribute("accountId", jwtUtils.getAccountId(jwt));
        filterChain.doFilter(request, response);
    }
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/auth/") || path.startsWith("/doc.html") || path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs");
    }
}
