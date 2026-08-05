package com.lazy.examsystem.security.filter;

import com.auth0.jwt.interfaces.DecodedJWT;
import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.common.util.JWTUtils;
import com.lazy.examsystem.common.util.JsonUtils;
import com.lazy.examsystem.pojo.enums.TokenStatus;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AccountService;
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
import java.util.List;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JWTUtils jwtUtils;
    private final AccountService accountService;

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
        Long accountId = jwtUtils.getAccountId(jwt);
        List<Long> roleIds = jwt.getClaim("roleIds").asList(Long.class);
        CurrentUser currentUser = CurrentUser.builder()
                .accountId(accountId)
                .profileId(jwt.getClaim("profileId").asLong())
                .institutionId(jwt.getClaim("institutionId").asLong())
                .permissions(jwtUtils.resolvePermissions(roleIds))
                .build();
        CurrentUserUtils.setCurrentUser(currentUser);

        UserDetails userDetails = jwtUtils.getUserDetails(jwt);
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);

        try {
            filterChain.doFilter(request, response);
        } finally {
            CurrentUserUtils.removeCurrentUser();
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/auth/") || path.startsWith("/doc.html") || path.startsWith("/swagger-ui") || path.startsWith("/v3/api-docs");
    }
}
