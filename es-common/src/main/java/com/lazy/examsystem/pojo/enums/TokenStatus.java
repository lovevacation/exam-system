package com.lazy.examsystem.pojo.enums;

import com.lazy.examsystem.common.result.RestBean;

public enum TokenStatus {
    VALID,
    VERSION_MISMATCH,
    ACCOUNT_BANNED,
    ACCOUNT_NOT_FOUND,
    ERROR;

    public RestBean<Integer> toRestBean() {
        switch (this) {
            case VERSION_MISMATCH:
                return RestBean.error(401, "权限已经变更，请重新登录", 1005);
            case ACCOUNT_BANNED:
                return RestBean.error(403, "用户被封禁", 1002);
            case ACCOUNT_NOT_FOUND:
                return RestBean.error(401, "账号或密码错误", 1001);
            case ERROR:
                return RestBean.error(500, "服务器错误", 9999);
            default:
                return RestBean.success();
        }
    }
}
