# Admin 模块开发任务

## 已完成

- [x] JWT 签发 + 验签
- [x] `token_version` 机制（JWT claims + Redis 缓存 + DB 回源）
- [x] `checkJWT` — 统一比对 jwt* vs cur*，返回 `TokenStatus` 枚举
- [x] `increaseJWT` — DB 原子更新 + 延迟双删
- [x] `JwtAuthenticationFilter` — checkJWT 失败时返回 JSON 错误 + 正确 HTTP 状态码
- [x] `GlobalExceptionHandler` — 各异常带 `@ResponseStatus` 返回正确 HTTP 状态码
- [x] `TokenStatus.toRestBean()` — 枚举自带错误信息转换

---

## 🔴 核心缺口：AdminController

当前 `increaseJWT` 写好了但没人调。需要新建 AdminController，串起整个封禁/改角色的链路。

### 1. 新建 `AdminController`

路径建议：`src/main/java/com/lazy/examsystem/controller/AdminController.java`

需要的端点（Phase 1 最小集）：

| 端点                               |  方法  | 说明                                     |
|----------------------------------|:----:|----------------------------------------|
| `/admin/ban/{accountId}`         | POST | 封禁用户：`enabled = false` + `increaseJWT` |
| `/admin/unban/{accountId}`       | POST | 解封用户：`enabled = true`                  |
| `/admin/change-role/{accountId}` | POST | 改角色：`role = newRole` + `increaseJWT`   |
| `/admin/users`                   | GET  | 查看所有用户（验证用）                            |

### 2. AdminController 依赖

- `AccountService` — 查/改 Account
- `JWTUtils.increaseJWT(accountId)` — 踢下线
- `JWTUtils.recordAccountStatus(account)` — 解封后重设缓存

### 3. 封禁流程

```
POST /admin/ban/1001
  → accountMapper.updateEnabled(1001, false)
  → jwtUtils.increaseJWT(1001)    // DB version+1 + 延迟双删
  → 用户下次请求 → Filter checkJWT → VERSION_MISMATCH → 401
```

### 4. 改角色流程

```
POST /admin/change-role/1001  body: { "role": "STUDENT" }
  → accountMapper.updateRole(1001, STUDENT)
  → jwtUtils.increaseJWT(1001)    // 强制重新登录拿新 role
```

### 5. AdminService（可选拆分）

如果 Controller 逻辑超过 5 行，建议抽 `AdminService`：

```
AdminController → AdminService.ban(accountId)
                   ├─ accountMapper.updateEnabled()
                   └─ jwtUtils.increaseJWT()
```

---

## 🟡 修 bug

- [ ] `AuthController` 改 `@RestController`（当前 `@Controller` 无 `@ResponseBody`）
- [ ] `AuthController` 清理无用 import（`AccountBannedException`、`StringRedisTemplate` 等）
- [ ] `SecurityConfig` 构造函数清理无用参数（`jwtUtils`、`accountMapper` 传入了但没用到）

---

## 🟢 验证（跑起来）

- [ ] 启动应用
- [ ] `POST /auth/login` → 拿到 token
- [ ] 带 token 访问受保护接口 → 200
- [ ] `POST /admin/ban/{id}` → 封禁
- [ ] 旧 token 再访问 → 401 "权限已变更，请重新登录"
- [ ] 重新登录 → 被封禁用户 → 403 "用户被封禁"

---

## 🔮 后续扩展（Phase 2）

- [ ] 批量踢人（遍历 Redis 中所有在线用户，逐个 increaseJWT）
- [ ] 操作日志（谁在什么时候封了谁）
- [ ] Admin 自身 profile 管理（my-entity.md 中的 Admin 表）
- [ ] 成绩分析看板
- [ ] 系统配置管理
