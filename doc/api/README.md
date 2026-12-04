# HTTP API

[OpenAPI 3.0.3 JSON](./openapi.json) 包含全部业务路由、参数结构和请求示例。文件使用内部引用，可直接导入 Swagger Editor、Apifox 或 Postman。导入后把服务地址改为实际网关或聚合服务地址，例如 http://localhost:8080。路径已包含 `/api`。

| 参数或机制 | 规则 |
| --- | --- |
| 认证 | 私有接口在会话模式接受同源浏览器 Cookie 或 Bearer 令牌。开发兼容模式使用 HTTP Basic。操作者来自认证账号。平台公开资源提供匿名 GET。机构对外空间与题库要求已登录账号，无需机构成员身份 |
| 机构与操作层级 | 通过 `GET /api/me/organizations` 获取有效机构关系。管理写入选择 `contextNodeId`，旧客户端可在支持的接口改传 `actorRole`。两者恰填一个 |
| 业务 ID | 由前置接口取得，服务端复查机构、空间、引用、版本及题位关系 |
| JSON 与附件 | JSON 请求使用 `application/json`。题目上传使用 `multipart/form-data`，包含 `revision`、`purpose`、`file` |
| 修订与幂等 | `revision` 取当前对象返回值。阅卷区分 `assignmentRevision` 与 `resultRevision`。机构内创建入口接受可选 `X-Policy-Revision`。`Idempotency-Key` 是否必填见各接口，重试应使用原键和内容 |
| 分页 | `limit` 为 1–100。字符串 `after` 使用 `nextCursor` 或上一页末项 ID。版本及快照使用整数游标。部分目录使用 `offset`。审计使用上一页末行的 `occurredAt`、`id` 作为 `beforeAt`、`beforeId`，旧客户端仍可使用 `offset` |
| 考试时间 | `startAt` 和 `endAt` 按 UTC 解释，使用无偏移 ISO 8601，例如 `2030-06-01T01:00:00` |
| 错误 | 400 参数错误，401 认证失败，403 权限不足，404 对象不存在或不可见，409 状态、修订或幂等冲突。应用业务错误通常返回带 `message` 的 JSON |

## 登录与机构上下文

1. 浏览器向 `POST /api/auth/browser-login` 提交 `login`、`password` 和 `X-Exam-Browser: 1`。成功响应设置 HttpOnly Cookie。页面启动时用 `GET /api/auth/browser-session` 恢复账号和仍有效的机构。使用 Cookie 的业务写请求需携带同一标记。
2. API 客户端可以使用 `POST /api/auth/login` 获取令牌，再通过 `Authorization: Bearer <accessToken>` 发送私有请求。
3. 平台操作可在无机构上下文时执行。平台管理资格通过 `GET /api/me/platform-access` 查询，平台公开资源从 `GET /api/public/platform/resources` 匿名访问。
4. 访问机构业务前，调用 `GET /api/me/organizations` 查有效机构，再向 `PUT /api/auth/organization` 发送 `{"orgId":"返回的机构 ID"}`。机构业务路径须使用当前已选机构 ID。
5. 返回平台调用 `DELETE /api/auth/organization`。退出账号调用 `POST /api/auth/logout`。 [运行配置](../development/服务拆分与启动.md#启用-redis-会话登录)

## 请求示例

本节示例使用 HTTP Basic 开发模式，curl 会提示输入密码。会话模式则用 Bearer 头替换 `-u "$LOGIN"`。示例变量取自实际服务地址和前置接口。

```sh
curl -u "$LOGIN" "$BASE_URL/api/me/organizations"

curl -u "$LOGIN" -X PUT -H 'Content-Type: application/json' \
  "$BASE_URL/api/organizations/$ORG/nodes/$CLASS/members/$MEMBER/categories/STUDENT" \
  -d "{\"contextNodeId\":\"$YEAR\",\"assigned\":true}"

curl -u "$LOGIN" -X POST \
  "$BASE_URL/api/organizations/$ORG/question-drafts/$DRAFT/attachments" \
  -F "revision=$REVISION" -F 'purpose=BODY' -F 'file=@diagram.png;type=image/png'

curl -u "$LOGIN" -H 'Content-Type: application/json' \
  "$BASE_URL/api/organizations/$ORG/learning/self-tests" \
  -d "{\"items\":[{\"spaceId\":\"$SPACE\",\"refId\":\"$REF\",\"versionId\":\"$VERSION\",\"maxScore\":2}]}"
```

正式考试依次保存快照、创建考试、预览候选、用预览摘要 `expectedRosterDigest` 发布，再由考生本人作答和交卷。阅卷完成后，组织者可配置成绩档位并归档。 [正式考试归档与权限核查](../development/正式考试归档与权限核查.md)

## 重新导出

使用 JDK 21 在仓库根目录执行 `./scripts/export-openapi.sh`，也可传入输出路径。导出测试使用内存库读取 Spring MVC 实际映射，再补充业务规则和示例。Springdoc 依赖仅在 Maven 的 `openapi` 测试配置生效。
