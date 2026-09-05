package com.lazy.examsystem.common.util;

import com.lazy.examsystem.pojo.runTime.CurrentUser;
import org.springframework.stereotype.Component;

@Component
public class CurrentUserUtils {
    public static final ThreadLocal<CurrentUser> currentUserThreadLocal = new ThreadLocal<>();
    public static CurrentUser getCurrentUser() {
        return currentUserThreadLocal.get();
    }
    public static void setCurrentUser(CurrentUser currentUser) {
        currentUserThreadLocal.set(currentUser);
    }
    public static void removeCurrentUser() {
        currentUserThreadLocal.remove();
    }
}
