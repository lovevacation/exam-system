#!/usr/bin/env python3
"""Run browser and HTTP role acceptance against a disposable H2 database."""
from contextlib import ExitStack
from datetime import datetime, timedelta, timezone
from pathlib import Path
from urllib.parse import parse_qs, urlsplit
import os
import secrets
import subprocess
import tempfile
import time

from playwright.sync_api import expect, sync_playwright
from smoke_services import free_port, stop_process, wait_port

ROOT = Path(__file__).resolve().parents[1]
JAR = ROOT / "es-manage/target/es-manage-0.0.1-SNAPSHOT.jar"
WEB = ROOT / "es-web"


def button(page, name):
    return page.get_by_role("button", name=name, exact=True)


def run(browser, url, secret, request):
    def api(method, path, auth=None, data=None, status=200, key=None):
        headers = {}
        if auth:
            headers["Authorization"] = "Bearer " + auth
        if key:
            headers["Idempotency-Key"] = key
        response = request.fetch("/api" + path, method=method, headers=headers, data=data)
        assert response.status == status, (method, path, response.status, response.text())
        return response.json() if response.body() else None

    def login(name, enter=False):
        page = browser.new_page()
        page.set_default_timeout(12000)
        page.goto(url)
        button(page, "登录").click()
        page.get_by_label("登录名", exact=True).fill(name)
        page.get_by_label("密码", exact=True).fill(secret)
        with page.expect_response("**/api/auth/browser-login") as login_response:
            button(page, "登录").click()
        assert login_response.value.status == 204, (name, login_response.value.status)
        if enter:
            button(page, "进入机构").click()
            expect(page.get_by_role("heading", name="题库管理")).to_be_visible()
        return page

    def ticket(login, org=None):
        auth = api("POST", "/auth/login", data={"login": login, "password": secret})["accessToken"]
        if org:
            api("PUT", "/auth/organization", auth, {"orgId": org})
        return auth

    def create_account(login):
        return api("POST", "/platform/accounts", platform, {"login": login, "password": secret})["id"]

    guest = browser.new_page()
    guest.goto(url)
    expect(guest.get_by_role("heading", name="平台公开资源")).to_be_visible()
    expect(button(guest, "机构管理")).to_have_count(0)
    api("GET", "/platform/resources", status=401)
    operator = login("platform-acceptance")
    expect(operator.get_by_role("heading", name="平台管理", exact=True)).to_be_visible()
    operator.get_by_label("标题", exact=True).fill("考生手册")
    operator.get_by_label("正文", exact=True).fill("正式考试须知")
    operator.get_by_label("附件（选填，最大 1 MiB）", exact=True).set_input_files(
        {"name": "guide.txt", "mimeType": "text/plain", "buffer": b"exam guide"})
    button(operator, "保存草稿").click()
    expect(operator.get_by_text("草稿已保存。")).to_be_visible()
    assert api("GET", "/public/platform/resources") == []
    button(operator, "公开发布").click()
    expect(button(operator, "取消公开")).to_be_visible()
    guest.reload()
    button(guest, "查看资源").click()
    guide = guest.get_by_role("link", name="guide.txt")
    expect(guide).to_be_visible()
    file_url = guide.get_attribute("href")
    assert guest.request.get(url + file_url).body() == b"exam guide"
    button(operator, "取消公开").click()
    expect(button(operator, "公开发布")).to_be_visible()
    assert guest.request.get(url + file_url).status == 404

    platform = ticket("platform-acceptance")
    org = api("POST", "/platform/organizations", platform,
              {"name": "角色验收机构", "accountId": create_account("root-manager")})
    org_id, root_id = org["id"], org["rootNodeId"]
    base = "/organizations/" + org_id
    templates = base + "/configuration-templates"
    expect(button(operator, "查询 VIP 权益")).to_be_disabled()
    operator.get_by_label("目标账号登录名").fill("root-manager")
    button(operator, "查询 VIP 权益").click()
    expect(operator.get_by_text("未开通", exact=False)).to_be_visible()
    local = datetime.now().replace(second=0, microsecond=0)
    operator.get_by_label("生效时间").fill((local - timedelta(minutes=5)).isoformat(timespec="minutes"))
    operator.get_by_label("到期时间").fill((local + timedelta(hours=2)).isoformat(timespec="minutes"))
    button(operator, "保存 VIP 有效期").click()
    expect(operator.get_by_text("VIP 权益已保存。", exact=True)).to_be_visible()
    root_ticket = ticket("root-manager")
    assert api("GET", "/me/platform-entitlements", root_ticket)["tier"] == "VIP"
    button(operator, "撤销 VIP").click()
    expect(operator.get_by_text("VIP 权益已撤销。", exact=True)).to_be_visible()
    assert api("GET", "/me/platform-entitlements", root_ticket)["tier"] == "USER"
    root_auth = ticket("root-manager", org_id)
    root_page = login("root-manager", enter=True)
    root_nav = root_page.get_by_role("navigation", name="工作台导航")
    for group_name, entry in (("任务中心", "正式考试"), ("教学资源", "题目编辑"),
                              ("任务中心", "考试管理"), ("机构与空间", "机构管理")):
        expect(button(root_nav.get_by_role("group", name=group_name), entry)).to_be_visible()
    root_page.set_viewport_size({"width": 390, "height": 480})
    button(root_page, "打开菜单").click()
    expect(button(root_page, "收起菜单")).to_have_attribute("aria-expanded", "true")
    button(root_nav.get_by_role("group", name="机构与空间"), "机构管理").click()
    expect(root_nav).to_be_hidden()
    expect(root_page.get_by_role("heading", name="机构管理")).to_be_visible()
    root_page.set_viewport_size({"width": 1280, "height": 720})
    expect(button(root_nav, "机构管理")).to_have_attribute("aria-current", "page")
    button(root_page, "推荐配置").click()
    root_page.get_by_label("选择模板").select_option("school-local-grading")
    expect(root_page.get_by_role("row").filter(has_text="层级管理员（可授阅卷权）")).to_have_count(2)
    expect(root_page.get_by_text("实际批卷仍需考试负责人分派。", exact=False)).to_be_visible()
    root_page.get_by_label("选择模板").select_option("school")
    root_page.get_by_label("新分支名称").fill("示范教学部")
    preview = root_page.get_by_role("group", name="组织架构预览")
    expect(preview.get_by_text("示范教学部", exact=True)).to_be_visible()
    expect(preview.get_by_text("一班", exact=True)).to_be_visible()
    root_page.get_by_role("checkbox", name="同时创建三个推荐私有空间并配置上表档位").check()
    root_page.once("dialog", lambda dialog: dialog.accept())
    button(root_page, "应用推荐配置").click()
    expect(root_page.get_by_text("已保存。", exact=True)).to_be_visible()

    view = api("GET", base, root_auth)
    nodes = {node["name"]: node["id"] for node in view["nodes"]}
    clazz, other, grade = nodes["一班"], nodes["二班"], nodes["年级"]
    assert len(view["assignments"]) == 1
    roles = {(role["nodeId"], role["name"]): role["id"] for role in view["roles"]}

    def bind(login, node, role):
        member = api("POST", base + "/members", root_auth,
                     {"contextNodeId": root_id, "name": login, "accountId": create_account(login)})["id"]
        api("PUT", base + "/roles/" + roles[node, role] + "/members/" + member, root_auth,
            {"contextNodeId": root_id, "assigned": True})
        return member, ticket(login, org_id)

    _, local = bind("local-manager", clazz, "层级管理员")
    _, organizer = bind("organizer", grade, "考试组织者")
    _, teacher = bind("teacher", clazz, "任课教师")
    grader_id, grader = bind("grader", clazz, "阅卷助教")
    _, student = bind("student", clazz, "学生")

    local_page = login("local-manager", enter=True)
    button(local_page, "机构管理").click()
    scopes = local_page.get_by_label("管理范围").locator('option:not([value=""])')
    expect(scopes).to_have_text(["角色验收机构 › 示范教学部 › 年级 › 一班"])
    tree = local_page.get_by_role("group", name="组织架构")
    button(tree, "二班").click()
    expect(local_page.get_by_text("该单位不在当前管理范围内。")).to_be_visible()
    expect(local_page.get_by_role("heading", name="新增下属单位")).to_have_count(0)
    expect(local_page.get_by_label("管理范围")).to_have_value(clazz)
    tree.get_by_role("button", name="一班 当前管理范围", exact=True).click()
    local_page.get_by_label("单位名称").fill("一班小组")
    button(local_page, "保存").click()
    expect(button(tree, "一班小组")).to_be_visible()
    expect(local_page.get_by_role("heading", name="移动单位")).to_have_count(0)
    button(tree, "一班小组").click()
    expect(button(local_page, "删除单位")).to_be_visible()
    local_page.once("dialog", lambda dialog: dialog.accept())
    button(local_page, "删除单位").click()
    expect(button(tree, "一班小组")).to_have_count(0)
    expect(local_page.get_by_role("heading", name="一班", exact=True)).to_be_visible()
    button(local_page, "身份与权限").click()
    expect(local_page.get_by_role("option", name="删除本层授权")).to_have_count(1)
    local_page.locator('select[name="code"]').select_option("SELF_LEARN")
    expect(local_page.get_by_role("option", name="恢复继承")).to_have_count(2)
    button(local_page, "推荐配置").click()
    local_page.get_by_label("选择模板").select_option("school")
    expect(button(local_page, "应用推荐配置")).to_be_disabled()
    api("GET", templates + "?contextNodeId=" + root_id, local, status=403)
    api("POST", base + "/nodes", local, {"contextNodeId": clazz, "parentId": other, "name": "越权"}, status=403)
    api("GET", templates + "?contextNodeId=" + clazz, student, status=403)
    api("GET", "/platform/resources", root_auth, status=403)

    spaces = {row["space"]["name"].split(" · ")[-1]: row["space"]["id"]
              for row in api("GET", base + "/spaces", root_auth)["items"]}
    bank, learning, archive = (spaces[name] for name in ("教师题库", "学习资料", "正式成绩归档"))
    teacher_page = login("teacher", enter=True)
    expect(button(teacher_page, "题目编辑")).to_be_visible()
    expect(button(teacher_page, "组卷")).to_be_visible()
    expect(button(teacher_page, "考试管理")).to_have_count(0)

    def question(space, content, key):
        draft = api("POST", base + "/question-drafts", teacher, {"targetSpaceId": space, "type": content["type"]}, key=key)
        path = base + "/question-drafts/" + draft["id"]
        saved = api("PUT", path, teacher, {"revision": draft["revision"], "content": content})
        return api("POST", path + "/complete", teacher, {"revision": saved["revision"]})

    content = {"type": "TEXT", "title": "说明依据", "body": {"text": "请证明结论"}, "solution": {"text": "仅阅卷参考"}}
    question_ref = question(bank, content, "formal")
    objective_content = {"type": "BOOLEAN", "title": "校对判断题", "body": {"text": "请判断陈述"},
                         "solution": {"value": True}}
    objective_ref = question(bank, objective_content, "formal-objective")
    api("GET", base + "/spaces/" + bank + "/questions/refs/" + question_ref["refId"], student, status=404)
    practice = question(learning, {"type": "BOOLEAN", "title": "判断题", "body": {"text": "判断"},
                                  "solution": {"value": True}}, "practice")
    revision = api("GET", base, root_auth)["policyRevision"]
    api("PUT", base + "/learning-policy", root_auth,
        {"contextNodeId": root_id, "revision": revision, "sessionSeconds": 180, "scoreSeconds": 300})
    api("POST", base + "/learning/practice", student, {"spaceId": learning, "refId": practice["refId"],
        "versionId": practice["versionId"], "maxScore": 1})
    api("POST", base + "/learning/practice", grader, {"spaceId": learning, "refId": practice["refId"],
        "versionId": practice["versionId"], "maxScore": 1}, status=403)

    organizer_page = login("organizer", enter=True)
    button(organizer_page, "考试管理").click()
    expect(organizer_page.get_by_label("发布单位").locator("option")).to_have_count(1)
    paper = api("POST", base + "/papers", organizer, {"title": "验收试卷"}, key="paper")
    snapshot = api("POST", base + "/papers/" + paper["id"] + "/snapshots", organizer, {
        "revision": 0, "snapshot": {
            "title": "验收试卷",
            "structure": {"sections": [{"id": "s", "title": "正式试卷", "groups": [
                {"id": "g", "type": "TEXT", "count": 1, "maxScore": 5},
                {"id": "judge", "type": "BOOLEAN", "count": 1, "maxScore": 2},
            ]}]},
            "items": [
                {"position": "g:1", "questionId": question_ref["questionId"], "versionId": question_ref["versionId"],
                 "spaceId": bank, "refId": question_ref["refId"], "content": content},
                {"position": "judge:1", "questionId": objective_ref["questionId"], "versionId": objective_ref["versionId"],
                 "spaceId": bank, "refId": objective_ref["refId"], "content": objective_content},
            ],
        }})
    now = datetime.now(timezone.utc).replace(tzinfo=None, microsecond=0)
    start, end = now + timedelta(seconds=5), now + timedelta(seconds=26)
    exam = api("POST", base + "/exams", organizer, {"contextId": grade, "config": {"title": "角色验收考试",
        "snapshotId": snapshot["id"], "startAt": start.isoformat(), "endAt": end.isoformat(), "durationMinutes": 2,
        "selectors": [{"nodeId": clazz, "roleId": roles[clazz, "学生"]}]}}, key="exam")
    path = base + "/exams/" + exam["id"]
    roster = api("POST", path + "/candidate-preview", organizer, {"revision": 0})
    assert roster["count"] == 1
    api("POST", path + "/publish", organizer, {"revision": 0, "expectedRosterDigest": roster["digest"]})
    api("GET", path + "/candidates", student, status=403)
    time.sleep(max(0, (start - datetime.now(timezone.utc).replace(tzinfo=None)).total_seconds()) + .2)
    session = api("POST", path + "/attempt/start", student, {})
    paper = api("GET", path + "/attempt/paper", student)
    assert "solution" not in paper["items"][0]["content"]
    api("POST", path + "/attempt/submit", student,
        {"revision": session["attempt"]["revision"], "answers": {
            "g:1": {"text": "考生证明"}, "judge:1": {"value": False}}})
    deadline = time.monotonic() + 10
    while True:
        rows = api("GET", path + "/results", organizer)["items"]
        if rows:
            result = rows[0]
            break
        assert time.monotonic() < deadline, "Submitted exam did not reach the grading queue"
        time.sleep(.2)
    task = api("POST", path + "/grading-assignments", organizer, {"assignments": [{"resultId": result["id"],
        "resultRevision": result["revision"], "assignmentRevision": result["assignmentRevision"],
        "graderMemberId": grader_id, "kind": "GRADE", "reason": ""}]})[0]
    api("GET", base + "/grading/tasks/" + task["id"], student, status=404)
    grader_page = login("grader", enter=True)
    button(grader_page, "阅卷工作台").click()
    button(grader_page, "打开任务").click()
    expect(grader_page.get_by_text("考生证明")).to_be_visible()
    grader_page.get_by_label("第 1 题 · item 得分", exact=False).fill("4.50")
    grader_page.once("dialog", lambda dialog: dialog.accept())
    button(grader_page, "完成阅卷").click()
    expect(grader_page.get_by_text("已完成阅卷。", exact=False)).to_be_visible()
    api("GET", path + "/my-result", student, status=403)
    time.sleep(max(0, (end - datetime.now(timezone.utc).replace(tzinfo=None)).total_seconds()) + .2)
    api("PUT", path + "/result-policy", organizer, {"revision": 0, "mode": "SCORE"})
    before = api("GET", path + "/my-result", student)["result"]
    auto = next(item for item in before["items"] if item["position"] == "judge:1")
    assert auto["mark"] == "AUTO" and auto["earnedScore"] == 0 and before["totalScore"] == 4.5
    owner_result = api("GET", path + "/results/" + before["id"], organizer)
    api("POST", path + "/grading-assignments", organizer, {"assignments": [{
        "resultId": before["id"], "resultRevision": owner_result["revision"],
        "assignmentRevision": owner_result["assignmentRevision"], "graderMemberId": grader_id,
        "kind": "CORRECTION", "reason": "复核判断题自动分",
    }]})
    button(grader_page, "我的任务").click()
    button(grader_page, "打开任务").click()
    grader_page.get_by_text("2. 校对判断题 · 1 项自动评分", exact=True).click()
    expect(grader_page.get_by_text("原自动评分 · 0 / 2 分", exact=True)).to_be_visible()
    grader_page.get_by_label("第 2 题 · item 得分", exact=False).fill("1.00")
    button(grader_page, "完成纠错").click()
    expect(grader_page.get_by_text("请填写改分或纠错理由。", exact=True)).to_be_visible()
    assert api("GET", path + "/my-result", student)["result"]["totalScore"] == 4.5
    grader_page.get_by_label("纠错理由", exact=True).fill("核对题意后给部分分")
    grader_page.once("dialog", lambda dialog: dialog.accept())
    button(grader_page, "完成纠错").click()
    expect(grader_page.get_by_text("已完成纠错。", exact=False)).to_be_visible()
    corrected = api("GET", path + "/my-result", student)["result"]
    assert corrected["id"] == before["id"] and corrected["totalScore"] == 5.5
    assert next(item for item in corrected["items"] if item["position"] == "judge:1")["mark"] == "MANUAL"
    assert corrected["items"][0] == before["items"][0]
    changes = api("GET", path + "/results/" + before["id"] + "/changes", organizer)["items"]
    assert any(row["position"] == "judge:1" and row["oldScore"] == 0 and row["newScore"] == 1
               and row["reason"] == "核对题意后给部分分" for row in changes)
    api("POST", path + "/archive", organizer, {"revision": 1, "spaceId": archive})
    api("GET", base + "/spaces/" + archive + "/exam-archives", student, status=404)
    student_page = login("student", enter=True)
    expect(button(student_page, "个人学习")).to_be_visible()
    student_nav = student_page.get_by_role("navigation", name="工作台导航")
    expect(button(student_nav.get_by_role("group", name="任务中心"), "阅卷工作台")).to_be_visible()
    expect(button(student_nav, "考试管理")).to_have_count(0)
    expect(button(student_nav, "机构管理")).to_have_count(0)
    button(student_page, "正式考试").click()
    button(student_page, "查看成绩").click()
    expect(student_page.get_by_role("dialog").get_by_text("5.5 / 7", exact=False).first).to_be_visible()
    expect(student_page.get_by_role("dialog").get_by_text("本人作答", exact=True)).to_have_count(0)
    score_dialog = student_page.get_by_role("dialog")
    judge_row = score_dialog.get_by_role("listitem").filter(has_text="题位 judge:1")
    button(judge_row, "标记错题").click()
    expect(button(judge_row, "已标记错题")).to_be_visible()
    button(score_dialog, "关闭").click()
    button(student_nav, "错题本").click()
    button(student_page, "查看错题").click()
    notebook = student_page.get_by_role("dialog")
    expect(notebook.get_by_text("原作答当前不可用。")).to_be_visible()
    notebook.get_by_label("备注与订正").fill("重看判断条件")
    button(notebook, "保存备注").click()
    expect(notebook.get_by_text("备注已保存。")).to_be_visible()
    button(notebook, "关闭").click()
    button(student_page, "查看错题").click()
    expect(notebook.get_by_label("备注与订正")).to_have_value("重看判断条件")
    student_page.once("dialog", lambda dialog: dialog.accept())
    button(notebook, "移除错题").click()
    expect(student_page.get_by_text("还没有标记的错题。")).to_be_visible()
    original = api("POST", base + "/learning/practice", student, {"spaceId": learning,
        "refId": practice["refId"], "versionId": practice["versionId"], "maxScore": 1})
    session = base + "/learning/sessions/" + original["record"]["id"]
    api("PATCH", session + "/answers", student, {"revision": 0, "answers": {"1": {"value": False}}})
    api("POST", session + "/submit", student, {"revision": 1})
    archived_wrong = api("POST", base + "/learning/wrong-questions", student, {
        "source": "LEARNING", "activityId": original["record"]["id"], "position": "1"})
    button(student_nav, "个人学习").click()
    button(student_nav, "错题本").click()
    button(student_page, "查看错题").click()
    expect(notebook.get_by_role("button", name="B 错误")).to_have_attribute("aria-pressed", "true")
    button(notebook, "开始重练").click()
    expect(button(student_page, "返回错题本")).to_be_visible()
    expect(student_page.get_by_role("button", name="B 错误")).to_have_attribute("aria-pressed", "false")
    student_page.get_by_role("button", name="A 正确").click()
    student_page.once("dialog", lambda dialog: dialog.accept())
    button(student_page, "提交作答").click()
    expect(student_page.get_by_text("总分 1 / 1", exact=True)).to_be_visible()
    button(student_page, "返回错题本").click()
    assert api("GET", base + "/learning/wrong-questions/" + archived_wrong["id"], student)["answer"]["value"] is False
    button(student_nav, "个人学习").click()
    student_page.get_by_label("选题策略").select_option("WRONG_QUESTION_RATIO")
    student_page.get_by_label("自测题数").fill("1")
    student_page.get_by_label("错题占比（%）").fill("100")
    student_page.get_by_role("group", name="错题候选", exact=False).get_by_role("checkbox").check()
    button(student_page, "开始自测").click()
    expect(student_page.get_by_role("heading", name="自测作答", exact=True)).to_be_visible()
    expect(student_page.get_by_role("button", name="B 错误")).to_have_attribute("aria-pressed", "false")
    button(student_page, "返回学习记录").click()
    student_page.get_by_label("选题策略").select_option("ORIGINAL_VERSION")
    student_page.get_by_role("group", name="错题候选", exact=False).get_by_role("checkbox").check()
    student_page.get_by_label("保存为可重复启动的自测计划").check()
    student_page.get_by_label("计划名称").fill("限时错题计划")
    student_page.get_by_label("作答时间").select_option("FROM_START")
    student_page.get_by_label("每次限时（分钟）").fill("1")
    student_page.get_by_label("作答次数上限").fill("2")
    button(student_page, "保存自测计划").click()
    plan_row = student_page.get_by_role("listitem").filter(has_text="限时错题计划")
    expect(plan_row.get_by_text("已用 0 / 2 次", exact=False)).to_be_visible()
    button(plan_row, "开始计划自测").click()
    expect(student_page.get_by_text("作答截止", exact=False)).to_be_visible()
    button(student_page, "返回学习记录").click()
    expect(plan_row.get_by_text("已用 1 / 2 次", exact=False)).to_be_visible()
    button(plan_row, "继续自测").click()
    expect(student_page.get_by_text("作答截止", exact=False)).to_be_visible()
    bank_details = api("GET", base + "/spaces/" + bank, root_auth)["space"]
    api("PUT", base + "/spaces/" + bank, root_auth, {
        "revision": bank_details["revision"], "name": bank_details["name"],
        "description": "面向登录用户", "status": "ACTIVE", "publicRead": True,
    })
    create_account("external-reader")
    reader = login("external-reader")
    expect(reader.get_by_text("普通用户", exact=True)).to_be_visible()
    # 用两页目录检查折叠后重新打开时的游标。随后恢复真实服务，继续验证跨机构阅读。
    def directory_page(route):
        cursor = parse_qs(urlsplit(route.request.url).query).get("after")
        items = range(20, 21) if cursor else range(20)
        route.fulfill(json={"items": [{"id": str(i), "name": f"分页机构 {i}"} for i in items],
                            "nextCursor": None if cursor else "19"})

    directory_pattern = "**/api/public/organizations?*"
    reader.route(directory_pattern, directory_page)
    summary = reader.get_by_text("机构对外资料", exact=True)
    summary.click()
    button(reader, "加载更多对外资料机构").click()
    expect(button(reader, "浏览资料")).to_have_count(21)
    summary.click()
    expect(button(reader, "浏览资料")).to_have_count(0)
    summary.click()
    expect(button(reader, "浏览资料")).to_have_count(20)
    summary.click()
    reader.unroute(directory_pattern, directory_page)
    reader.get_by_text("机构对外资料", exact=True).click()
    button(reader, "浏览资料").click()
    button(reader, "查看空间题库").click()
    question_row = reader.locator("li").filter(has_text="校对判断题")
    button(question_row, "查看题目").click()
    expect(reader.get_by_role("dialog").get_by_text("请判断陈述", exact=True)).to_be_visible()
    api("GET", "/public" + base + "/spaces/" + bank + "/questions", status=401)
    audit = operator.locator("section").filter(has=operator.get_by_role("heading", name="平台操作审计", exact=True)).last
    button(audit, "刷新审计").click()
    rows = audit.locator("tbody tr")
    expect(rows).to_have_count(20)
    first_page = rows.all_text_contents()
    create_account("audit-between-pages")
    button(audit, "下一页").click()
    expect(rows.first).to_be_visible()
    assert not set(first_page).intersection(rows.all_text_contents())
    button(audit, "上一页").click()
    expect(rows).to_have_count(20)
    assert rows.all_text_contents() == first_page
    print("PASS: VIP grant/revoke and logged-in nonmember browsing of published material")
    print("PASS: guest, platform, root, delegated manager, organizer, teacher, grader and student")


def main():
    assert JAR.exists() and (WEB / "dist/index.html").exists(), "Package Java and build the web app first"
    api_port, web_port = free_port(), free_port()
    secret = secrets.token_urlsafe(24)
    with tempfile.TemporaryDirectory(prefix="exam-roles-") as folder, ExitStack() as cleanup:
        log = cleanup.enter_context((Path(folder) / "server.log").open("w+"))
        env = dict(os.environ, PORT=str(api_port), SERVER_ADDRESS="127.0.0.1",
                   EXAM_DB_URL="jdbc:h2:mem:roles_acceptance;DB_CLOSE_DELAY=-1",
                   EXAM_DB_USER="sa", EXAM_DB_PASSWORD="", EXAM_AUTH_MODE="session",
                   EXAM_AUTH_COOKIE_SECURE="false", EXAM_AUTH_REDIS_PREFIX="exam:roles:" + secrets.token_hex(8) + ":",
                   EXAM_PLATFORM_LOGIN="platform-acceptance", EXAM_PLATFORM_PASSWORD=secret)
        try:
            backend = subprocess.Popen([os.environ.get("JAVA", "java"), "-jar", str(JAR)],
                                       cwd=folder, env=env, stdout=log, stderr=log)
            cleanup.callback(stop_process, backend)
            wait_port(backend, api_port)
            web = subprocess.Popen([str(WEB / "node_modules/.bin/vite"), "preview", "--host", "127.0.0.1",
                                    "--port", str(web_port), "--strictPort"],
                                   cwd=WEB, env=dict(os.environ, EXAM_API_TARGET=f"http://127.0.0.1:{api_port}"),
                                   stdout=log, stderr=log)
            cleanup.callback(stop_process, web)
            wait_port(web, web_port)
            with sync_playwright() as playwright:
                url = f"http://127.0.0.1:{web_port}"
                browser = playwright.chromium.launch(executable_path=os.environ.get("CHROMIUM"))
                run(browser, url, secret, playwright.request.new_context(base_url=url))
        except Exception:
            log.seek(0)
            print(log.read())
            raise


if __name__ == "__main__":
    main()
