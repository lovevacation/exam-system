package com.lazy.examsystem.auth;

import static com.lazy.examsystem.common.DomainException.require;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.*;
import java.security.spec.*;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/** 网关内部身份凭据的签发和验签。业务服务只需验签公钥。 */
@Component
@ConditionalOnExpression(
    "'${exam.auth.mode:basic}' == 'gateway' or '${exam.auth.mode:basic}' == 'upstream'")
public class GatewayIdentity {
  public static final String HEADER = "X-Exam-Identity";
  private static final Set<String> SERVICES = Set.of("org", "space", "question", "exam");
  private static final String ISSUER = "exam-auth";
  private final ObjectMapper json;
  private final String audience;
  private final PublicKey verifier;
  private final PrivateKey signer;

  public GatewayIdentity(
      ObjectMapper json,
      @Value("${exam.auth.mode}") String mode,
      @Value("${exam.auth.audience:org}") String audience,
      @Value("${exam.auth.public-key:}") String publicKey,
      @Value("${exam.auth.private-key:}") String privateKey) {
    this.json = json;
    this.audience = audience;
    if (!SERVICES.contains(audience) || mode.equals("gateway") != audience.equals("org"))
      throw new IllegalArgumentException("Invalid gateway identity audience");
    try {
      var keys = KeyFactory.getInstance("Ed25519");
      verifier = keys.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)));
      signer =
          mode.equals("gateway")
              ? keys.generatePrivate(
                  new PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKey)))
              : null;
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      throw new IllegalArgumentException("Invalid gateway identity key configuration", e);
    }
  }

  public record Identity(
      String issuer,
      String audience,
      String accountId,
      String orgId,
      String memberId,
      String method,
      String uri,
      long expiresAtMs) {}

  String sign(AccountSessions.Verified verified, String service, String method, String uri) {
    require(
        SERVICES.contains(service)
            && method != null
            && uri != null
            && uri.startsWith("/api/")
            && uri.length() <= 4096,
        400,
        "无效的网关认证请求");
    var s = verified.session();
    // 内部凭据同时受会话与账号状态期限约束，并限制在本次路由和请求使用。
    long end =
        Math.min(
            Instant.now().plusSeconds(30).toEpochMilli(),
            Math.min(s.expiresAt().toEpochMilli(), verified.accountExpiresAt().toEpochMilli()));
    require(end > System.currentTimeMillis(), 401, "会话已到期");
    try {
      byte[] data =
          json.writeValueAsBytes(
              new Identity(
                  ISSUER, service, s.accountId(), s.orgId(), s.memberId(), method, uri, end));
      var signature = Signature.getInstance("Ed25519");
      signature.initSign(signer);
      signature.update(data);
      var b64 = Base64.getUrlEncoder().withoutPadding();
      return b64.encodeToString(data) + "." + b64.encodeToString(signature.sign());
    } catch (GeneralSecurityException | java.io.IOException e) {
      throw new IllegalStateException(e);
    }
  }

  Identity verify(String signed, String method, String uri) {
    if (signed == null || signed.length() > 8192) throw AccountSessions.unauthorized();
    String[] fields = signed.split("\\.", -1);
    if (fields.length != 2) throw AccountSessions.unauthorized();
    try {
      var b64 = Base64.getUrlDecoder();
      byte[] data = b64.decode(fields[0]), proof = b64.decode(fields[1]);
      var signature = Signature.getInstance("Ed25519");
      signature.initVerify(verifier);
      signature.update(data);
      if (!signature.verify(proof)) throw AccountSessions.unauthorized();
      var identity = json.readValue(data, Identity.class);
      if (!ISSUER.equals(identity.issuer())
          || !audience.equals(identity.audience())
          || identity.expiresAtMs() <= System.currentTimeMillis()
          || !method.equals(identity.method())
          || !uri.equals(identity.uri())
          || identity.accountId() == null) throw AccountSessions.unauthorized();
      return identity;
    } catch (GeneralSecurityException | java.io.IOException | IllegalArgumentException e) {
      throw AccountSessions.unauthorized();
    }
  }
}
