package com.lazy.examsystem.service;

import com.lazy.examsystem.pojo.runTime.CurrentUser;

/**
 * @author lazyp
 *
 */

public interface AuthService {

    String switchProfile(Long accountId, Long jwtVersion, Long profileId, Long institutionId);
    void logout(Long accountId);
    void bindLearnerProfile(Long accountId, Long institutionId, String studentNo);
    void bindTutorProfile(Long accountId, Long institutionId, String teacherNo);

}
