package com.lazy.examsystem.common.constparams;

public class Const {
    public static String JWT_INVALID_HEADER = "invalidated_tokens:";
    public static Integer maxPageSize = 100;

    /** JWT 版本号（强制下线用） */
    public static final String JWT_VERSION_KEY_PREFIX = "user:version:";
    /** 角色权限缓存 */
    public static final String PERMISSIONS_KEY_PREFIX = "institution:permissions:";
}
