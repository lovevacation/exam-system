package com.lazy.examsystem.common.exception.handler;

import com.lazy.examsystem.common.exception.*;
import com.lazy.examsystem.common.result.RestBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(IllegalArgsException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public RestBean<Integer> handleIllegalArgsException(IllegalArgsException e) {
        return RestBean.error(400, "不合法的参数", 1000);
    }

    @ExceptionHandler(UsernameNotFoundException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public RestBean<Integer> usernameNotFoundException(UsernameNotFoundException e) {
        return RestBean.error(401, "账号或密码错误", 1001);
    }

    @ExceptionHandler(AuthenticationException.class)
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    public RestBean<Integer> authenticationException(AuthenticationException e) {
        return RestBean.error(401, "账号或密码错误", 1001);
    }

    @ExceptionHandler(AccountBannedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public RestBean<Integer> accountBannedException(AccountBannedException e) {
        return RestBean.error(403, "用户被封禁", 1002);
    }

    @ExceptionHandler(ExceptionAndRollback.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public RestBean<Integer> exceptionAndRollback(ExceptionAndRollback e) {
        return RestBean.error(500, "服务器内部错误，并触发回滚", 1003);
    }

    @ExceptionHandler(JWTIncreaseException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public RestBean<Integer> exception(JWTIncreaseException e) {
        return RestBean.error(500, "JWT版本号增加异常", 1004);
    }

    @ExceptionHandler(PermissionDeniedException.class)
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public RestBean<Integer> permissionDeniedException(PermissionDeniedException e) {
        return RestBean.error(403, "权限不足", 1005);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public RestBean<Integer> handleMessageNotReadable() {
        return RestBean.error(400, "请求体格式错误", 1006);
    }

    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public RestBean<Integer> handleGeneralException(Exception e) {
        return RestBean.error(500, "服务器内部错误", 9999);
    }
}
