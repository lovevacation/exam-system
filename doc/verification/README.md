# 设计验证脚本

这些 Python 脚本验证独立的设计样例。集成验证使用[仓库的后端测试](../../README.md#验证)。

| 脚本 | 验证范围 |
| --- | --- |
| [identity_v08_spec.py](./identity_v08_spec.py) | v0.8 身份范围、能力继承和拒绝样例 |
| [exam_business_spec.py](./exam_business_spec.py) | 题库、组卷和考试流程中的业务与权限条件 |
| [result_records_spec.py](./result_records_spec.py) | 正式成绩、个人入口、历史记录及纠错样例 |

从仓库根目录执行相应文件，例如 `python3 doc/verification/identity_v08_spec.py`。
