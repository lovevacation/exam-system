# Exam System rebuild

后端采用 Java 21、Spring Boot、Spring Security 和 MyBatis-Plus。支持独立业务服务和聚合服务两种运行方式。

[接口参数与示例](doc/api/README.md) · [OpenAPI JSON](doc/api/openapi.json) · [模块与代码包](doc/development/模块与代码包.md) · [文档总览](doc/README.md) · [服务拆分与启动](doc/development/服务拆分与启动.md)

[前端首版与运行方式](es-web/README.md)

## 本地运行

需要完整 JDK 21（包括 javac），Maven Wrapper 会下载 Maven 3.9.9。运行应用前，在 MySQL 8.4 中创建空数据库和应用账号，并让该账号拥有执行 Flyway 迁移所需的权限。

```sh
./mvnw test
./mvnw package
export EXAM_DB_USER=exam_app
read -rs EXAM_DB_PASSWORD
export EXAM_DB_PASSWORD
export EXAM_PLATFORM_LOGIN=platform
# 输入至少12字符且不超过72字节的初始化密码，避免写入源码
read -rs EXAM_PLATFORM_PASSWORD
export EXAM_PLATFORM_PASSWORD
java -jar es-manage/target/es-manage-0.0.1-SNAPSHOT.jar
```

应用默认监听 8080，连接 `127.0.0.1:3306/exam`，Flyway 在该 MySQL 数据库中创建或升级表。平台初始化账号与数据库连接账号分别配置，密码由部署环境提供。初始化参数只在账号不存在时创建平台管理员，重复启动不重置密码。普通账号由平台管理员创建。

可配置`PORT`、`EXAM_DB_URL`、`EXAM_DB_USER`、`EXAM_DB_PASSWORD`。集成测试显式使用 H2 内存库。MySQL 8.4 已验证空库迁移和建表快照导入。已有 H2 文件的数据需要另行迁移。

默认本地模式使用 HTTP Basic。产品登录已支持账号密码与可撤销 Redis 会话，对外通过 HTTPS。 [启用 Redis 会话登录](doc/development/服务拆分与启动.md#启用-redis-会话登录)

### 环境文件与建表

聚合后端提供 [.env.example](.env.example)。从仓库根目录复制并按需填写，启动 shell 会导入变量：

```sh
cp .env.example .env
# 首次启动空库时，在 .env 中填写平台初始化账号与密码。
set -a
. ./.env
set +a
java -jar es-manage/target/es-manage-0.0.1-SNAPSHOT.jar
```

模板选用会话模式，需要可连接的 Redis。仅测试 HTTP Basic API 时设置 `EXAM_AUTH_MODE=basic`。前端的 `es-web/.env.local` 独立配置，参见 [前端运行说明](es-web/README.md)。正常启动由 Flyway 自动建表。SQL 源文件和 MySQL 建表快照见 [数据库建表与迁移](doc/data-design/数据库建表与迁移.md)。

## 操作入口

私有请求按部署使用 Bearer 会话或 HTTP Basic，显式公开 GET 入口可匿名，变更请求使用 JSON。机构管理请求传入所选操作层级 `contextNodeId`。服务端在该机构、该层级内查找当前成员持有且启用本层 LEVEL_MANAGE 的身份。目标可以位于本层或其下级。任命或划分人员时，须有一个管理身份同时覆盖本次直接与间接产生的全部授权。已有客户端仍可单独传 `actorRole`，按该身份校验；两个字段同时传入或都省略返回 400。

| 请求 | 输入／用途 |
| --- | --- |
| POST /api/platform/accounts | `{login,password}` 创建普通账号，仅平台管理 |
| POST /api/platform/organizations | `{name,accountId}` 创建机构及首位根管理，仅平台管理 |
| GET /api/organizations/{org} | 当前机构人员、层级、身份、任职目录 |
| POST /api/organizations/{org}/members | `{contextNodeId,accountId,name}` 纳入机构人员 |
| POST /api/organizations/{org}/nodes | `{contextNodeId,parentId,name}` 创建下级 |
| POST /api/organizations/{org}/roles | `{contextNodeId,nodeId,parentRoleId?,name}` 创建身份，父身份可空 |
| PUT /api/organizations/{org}/roles/{role}/capabilities/{code} | `{contextNodeId,allowed}`；true/false明确配置，null恢复继承 |
| PUT /api/organizations/{org}/roles/{role}/members/{member} | `{contextNodeId,assigned}` 任命或解除；同组接任后可自退 |
| PUT /api/organizations/{org}/nodes/{node}/members/{member} | `{contextNodeId,assigned}` 调整目标层级的人员归属 |
| POST /api/organizations/{org}/spaces | `{contextNodeId,name}` 根管理创建空间；有多个合格身份时按身份 ID 排序，第一个取得新空间 MANAGE |
| PUT /api/organizations/{org}/roles/{role}/spaces/{space} | `{contextNodeId,level}`；0关闭、1读取、2维护、3管理；null恢复继承 |
| GET /api/organizations/{org}/permissions?node={node}&space={space} | 当前人的能力；space可省略 |
| GET /api/organizations/{org}/audit-events?contextNodeId={node} | 根范围管理分页读取配置日志，可选 limit（1–100，默认100）与 offset（非负，默认0） |

机构初始化的首位管理显式授予当前全部六项功能包，后续管理身份不自动全权。上下文能力LEVEL_MANAGE、EXAM_ORGANIZE按本层持有身份的本地配置判定；QUESTION_MAINTAIN、PAPER_ASSEMBLE、GRADE、SELF_LEARN可以逻辑继承。同路径覆盖，独立分支合并；明确授权不按授予来源回收。

层级移动及删除、人员状态及绑定、身份状态及继承、审计筛选和自测策略见 OpenAPI。

## 验证

`./mvnw test`运行自动化测试，含认证、越权、事务回滚及两位管理员并发退出。测试不依赖外部MySQL或Redis。

```sh
./mvnw package
python3 scripts/smoke-test.py
```

冒烟检查使用临时数据库、随机密码和临时端口，真实启动打包服务，创建机构，再停止并重启，验证账号认证、机构、权限、空间与目录持久化、题目发布与答案保护，附件字节的重启恢复，以及试卷结构、手工锁定与随机填充结果恢复。可设置`JAVA=/path/to/java`。不会读取或修改默认data目录。

[设计文档](doc/README.md) · [实现状态与后续批次](doc/development/开发进度.md)

空间API与安全边界详见[空间访问控制实现](doc/development/空间访问控制.md)。空间READ仅允许对应资源类型的合法投影，不自动开放答案或运行期考试数据。

成员划分也参与逻辑继承，配置仍绑定本层身份，详见[成员划分继承](doc/development/成员划分继承.md)。

[题库业务接口、内容结构与验收](doc/development/题库业务实现.md)。创建、修订和复制题目草稿需提供Idempotency-Key；普通题库读取始终不含答案／解析。

[组卷接口与权重规则](doc/development/组卷业务实现.md)：保留手工填充，默认只补空位，显式重填保留锁定题。权重影响合格候选的选择偏好，不能放宽题型、去重和权限约束。

组卷已支持[完整整卷快照保存](doc/development/试卷结构与整卷快照.md)：浏览器整卷提交，保存时核验所有来源；考试发布选择并绑定既有快照，不再从原题拼装。参见[考试创建与发布](doc/development/考试创建与发布.md)，[考生作答与交卷](doc/development/考生作答与交卷.md)已实现；[自动评分与阅卷成绩](doc/development/自动评分与阅卷成绩.md)和[正式考试归档与权限核查](doc/development/正式考试归档与权限核查.md)均已实现。
