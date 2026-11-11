package com.lazy.examsystem.controller;

import com.lazy.examsystem.common.result.RestBean;
import com.lazy.examsystem.common.util.CurrentUserUtils;
import com.lazy.examsystem.pojo.runTime.CurrentUser;
import com.lazy.examsystem.service.AuthService;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;

    @PostMapping("/login")
    public RestBean<String> login(@RequestParam String username,
                                  @RequestParam String password, HttpServletRequest request) throws ServletException {
        request.login(username, password);
        String token = authService.switchProfile(CurrentUserUtils.getCurrentUser().getAccountId(),)
                CurrentUserUtils.getCurrentUser().getJwtVersion(),
                CurrentUserUtils.getCurrentUser().getProfileId(),
                CurrentUserUtils.getCurrentUser().getInstitutionId());  
        return RestBean.success(token);
    }

    @PostMapping("/logout")
    public RestBean<String> logout() {
        authService.logout(CurrentUserUtils.getCurrentUser().getAccountId());
        return RestBean.success();
    }
    @PostMapping("/switch-profile")
    public RestBean<String> switchProfile(@RequestParam Long profileId,
                                          @RequestParam Long institutionId)
    {
        CurrentUser currentUser = CurrentUserUtils.getCurrentUser();
        String token = authService.switchProfile(currentUser.getAccountId(),currentUser.getJwtVersion(), profileId, institutionId);
        return RestBean.success(token);
    }
    /** 学生绑定身份卡：机构 + 学号 → 找到 LearnerProfile 绑定当前账号 */
    @PostMapping("/bind-learner")
    public RestBean<String> bindLearner(@RequestParam Long institutionId,
                                        @RequestParam String studentNo) {
        authService.bindLearnerProfile(CurrentUserUtils.getCurrentUser().getAccountId(),
                institutionId, studentNo);
        return RestBean.success();
    }

    /** 教师绑定身份卡：机构 + 工号 → 找到 TutorProfile 绑定当前账号 */
    @PostMapping("/bind-tutor")
    public RestBean<String> bindTutor(@RequestParam Long institutionId,
                                      @RequestParam String teacherNo) {
        authService.bindTutorProfile(CurrentUserUtils.getCurrentUser().getAccountId(),
                institutionId, teacherNo);
        return RestBean.success();
    }
}
