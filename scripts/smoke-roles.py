#!/usr/bin/env python3
"""Run browser and HTTP role acceptance against a disposable H2 database."""
from contextlib import ExitStack
from datetime import datetime, timedelta, timezone
from pathlib import Path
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
    root_auth = ticket("root-manager", org_id)
    root_page = login("root-manager", enter=True)
    root_nav = root_page.get_by_role("navigation", name="工作台导航")
    for group_name, entry in (("学习与考试", "我的考试"), ("教学资源", "题目编辑"),
                              ("考务管理", "考试组织"), ("机构与空间", "机构管理")):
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
    expect(root_page.get_by_text("实际批卷仍需考试负责人分派任务。", exact=False)).to_be_visible()
    root_page.get_by_label("选择模板").select_option("school")
    root_page.get_by_label("新分支名称").fill("示范教学部")
    preview = root_page.get_by_role("group", name="模板层级预览")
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
    scopes = local_page.get_by_label("操作层级").locator('option:not([value=""])')
    expect(scopes).to_have_text(["角色验收机构 / 示范教学部 / 年级 / 一班"])
    tree = local_page.get_by_role("group", name="机构层级")
    button(tree, "二班").click()
    expect(local_page.get_by_text("此节点位于当前操作范围之外。")).to_be_visible()
    expect(local_page.get_by_role("heading", name="新建下级")).to_have_count(0)
    expect(local_page.get_by_label("操作层级")).to_have_value(clazz)
    tree.get_by_role("button", name="一班 当前操作层级", exact=True).click()
    local_page.get_by_label("层级名称").fill("一班小组")
    button(local_page, "保存").click()
    expect(button(tree, "一班小组")).to_be_visible()
    expect(local_page.get_by_role("heading", name="移动层级")).to_have_count(0)
    button(tree, "一班小组").click()
    expect(button(local_page, "删除层级")).to_be_visible()
    local_page.once("dialog", lambda dialog: dialog.accept())
    button(local_page, "删除层级").click()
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
    expect(button(teacher_page, "考试组织")).to_have_count(0)

    def question(space, content, key):
        draft = api("POST", base + "/question-drafts", teacher, {"targetSpaceId": space, "type": content["type"]}, key=key)
        path = base + "/question-drafts/" + draft["id"]
        saved = api("PUT", path, teacher, {"revision": draft["revision"], "content": content})
        return api("POST", path + "/complete", teacher, {"revision": saved["revision"]})

    content = {"type": "TEXT", "title": "说明依据", "body": {"text": "请证明结论"}, "solution": {"text": "仅阅卷参考"}}
    question_ref = question(bank, content, "formal")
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
    button(organizer_page, "考试组织").click()
    expect(organizer_page.get_by_label("考试组织层级").locator("option")).to_have_count(1)
    paper = api("POST", base + "/papers", organizer, {"title": "验收试卷"}, key="paper")
    snapshot = api("POST", base + "/papers/" + paper["id"] + "/snapshots", organizer, {
        "revision": 0, "snapshot": {"title": "验收试卷", "structure": {"sections": [{"id": "s", "title": "主观题",
            "groups": [{"id": "g", "type": "TEXT", "count": 1, "maxScore": 5}]}]}, "items": [{
                "position": "g:1", "questionId": question_ref["questionId"], "versionId": question_ref["versionId"],
                "spaceId": bank, "refId": question_ref["refId"], "content": content}]}})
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
        {"revision": session["attempt"]["revision"], "answers": {"g:1": {"text": "考生证明"}}})
    result = api("GET", path + "/results", organizer)["items"][0]
    task = api("POST", path + "/grading-assignments", organizer, {"assignments": [{"resultId": result["id"],
        "resultRevision": result["revision"], "assignmentRevision": result["assignmentRevision"],
        "graderMemberId": grader_id, "kind": "GRADE", "reason": ""}]})[0]
    api("GET", base + "/grading/tasks/" + task["id"], student, status=404)
    grader_page = login("grader", enter=True)
    button(grader_page, "阅卷工作台").click()
    button(grader_page, "打开任务").click()
    expect(grader_page.get_by_text("考生证明")).to_be_visible()
    grader_page.get_by_label("得分").fill("4.50")
    grader_page.once("dialog", lambda dialog: dialog.accept())
    button(grader_page, "完成阅卷").click()
    expect(grader_page.get_by_text("已完成阅卷。", exact=False)).to_be_visible()
    api("GET", path + "/my-result", student, status=403)
    time.sleep(max(0, (end - datetime.now(timezone.utc).replace(tzinfo=None)).total_seconds()) + .2)
    api("PUT", path + "/result-policy", organizer, {"revision": 0, "mode": "SCORE"})
    api("POST", path + "/archive", organizer, {"revision": 1, "spaceId": archive})
    api("GET", base + "/spaces/" + archive + "/exam-archives", student, status=404)
    student_page = login("student", enter=True)
    expect(button(student_page, "个人学习")).to_be_visible()
    student_nav = student_page.get_by_role("navigation", name="工作台导航")
    expect(button(student_nav.get_by_role("group", name="考务管理"), "阅卷工作台")).to_be_visible()
    expect(button(student_nav, "考试组织")).to_have_count(0)
    expect(button(student_nav, "机构管理")).to_have_count(0)
    button(student_page, "我的考试").click()
    button(student_page, "查看成绩").click()
    expect(student_page.get_by_role("dialog").get_by_text("4.5 / 5", exact=False).first).to_be_visible()
    expect(student_page.get_by_role("dialog").get_by_text("本人作答", exact=True)).to_have_count(0)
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
