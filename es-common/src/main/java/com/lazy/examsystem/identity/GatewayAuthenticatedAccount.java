package com.lazy.examsystem.identity;

/** 仅对当前请求中已经过网关认证且在业务端验签的账号返回 true。 */
public interface GatewayAuthenticatedAccount {
  boolean matches(String accountId);
}
