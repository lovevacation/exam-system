# Exam System rebuild

沿用 Java 21、Spring Boot 3.5.13、Maven 多模块、MyBatis-Plus 与 Spring Security。当前已实现第一批后端：账号认证、机构初始化、人员、层级、横向身份、权限配置、空间档位及管理员交接；空间资料、公开读取、启停、目录及引用分享也已实现。题库草稿、版本、空间检索、答案投影和附件已实现API；手工组卷、结构随机填充及空间加权也已实现；考试创建与发布、固定名单和个人考试条目已实现；考生作答、保存、交卷与超时处理已实现；自动评分、阅卷分派、人工评分、纠错与成绩开放已实现；自测尚未实现，不应当作完整考试产品。

四个业务服务可以分别启动，通过网关沿用现有 HTTP API。模块职责、共享数据库边界及多进程验证命令见[服务拆分与启动](doc/development/服务拆分与启动.md)。

## 本地运行

需要完整 JDK 21（包括javac），Maven Wrapper会下载Maven 3.9.9。

```sh
./mvnw test
./mvnw package
export EXAM_PLATFORM_LOGIN=platform
# 输入至少12字符且不超过72字节的初始化密码，避免写入源码
read -rs EXAM_PLATFORM_PASSWORD
export EXAM_PLATFORM_PASSWORD
java -jar es-manage/target/es-manage-0.0.1-SNAPSHOT.jar
```

默认端口8080，数据存入当前工作目录的`data/exam` H2文件，Flyway自动建新表。默认没有测试账号、固定密码或开放接口。初始化参数只在账号不存在时创建平台管理员，重复启动不重置密码。普通账号由平台管理员创建。

可配置`PORT`、`EXAM_DB_URL`、`EXAM_DB_USER`、`EXAM_DB_PASSWORD`。MySQL驱动和Flyway支持已保留，但当前集成测试使用H2；MySQL须另做兼容验证。请为重建版本使用新数据库；没有执行旧数据库清空或旧数据自动迁移。

私有API暂采用无会话HTTP Basic，外部访问须由HTTPS承载；JWT刷新、Redis会话、浏览器登录页尚未实现。身份由认证服务确定，不能传请求体伪造操作者。

## 操作入口

私有请求需HTTP Basic，显式公开GET入口无需登录，变更请求JSON格式。机构管理请求传入所选操作层级 `contextNodeId`。服务端在该机构、该层级内查找当前成员持有且启用本层 LEVEL_MANAGE 的身份。目标可以位于本层或其下级。任命或划分人员时，须有一个管理身份同时覆盖本次直接与间接产生的全部授权。已有客户端仍可单独传 `actorRole`，按该身份校验；两个字段同时传入或都省略返回 400。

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

首批没有提供节点迁移／删除、人员解绑停用、身份继承修改、复杂日志检索接口。不能通过直接修改数据库绕过管理保护。

## 验证

`./mvnw test`运行276项自动化测试，含认证、越权、事务回滚及两位管理员并发退出。测试不依赖外部MySQL或Redis。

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
