# 设计验证脚本

这些 Python 脚本验证独立的设计样例。集成验证使用[仓库的后端测试](../../README.md#验证)。

[正式考试交卷性能报表](./正式考试交卷性能报表.md)记录 20 道客观题的同步评分与队列评分对照，以及已经验证的后端优化指标。

## 随机数据规模验收

[scale-acceptance.py](../../scripts/scale-acceptance.py) 使用独立的 MySQL 8.4、Redis、Caddy 和四个业务服务。脚本从真实 HTTP 入口创建随机测试数据，检查题库筛选及分页、冻结名单、正式考试与课堂小测并发作答、成绩正确性、越权拒绝和归档。默认种子为 `20261124`，生成 384 名学生、1,200 道题和 80 场草稿，并以 64 人、256 人的并发批次作答。题库内容、人员分组和作答样本由种子决定。小测题目由业务服务随机抽取。

准备 JDK 21、Caddy、Docker 与 OpenSSL，先打包服务，再从仓库根目录运行。

```sh
./mvnw -DskipTests package
python3 scripts/scale-acceptance.py
```

可用 `JAVA` 和 `CADDY` 指定二进制文件路径。运行时输出 JSON Lines，包含每阶段的请求数、结果和延迟分位数。使用 `--help` 查看如何调整数据量、并发批次和服务日志路径。报告中的并发批次使用同步起发，成功以业务断言为准。 [实测报告](./随机数据规模验收.md)

## 独立设计验证脚本

| 脚本 | 验证范围 |
| --- | --- |
| [identity_v08_spec.py](./identity_v08_spec.py) | v0.8 身份范围、能力继承和拒绝样例 |
| [exam_business_spec.py](./exam_business_spec.py) | 题库、组卷和考试流程中的业务与权限条件 |
| [result_records_spec.py](./result_records_spec.py) | 正式成绩、个人入口、历史记录及纠错样例 |

从仓库根目录执行相应文件，例如 `python3 doc/verification/identity_v08_spec.py`。
