package com.lazy.examsystem.common.exception.handler;

import com.lazy.examsystem.common.exception.AccountBannedException;
import com.lazy.examsystem.common.exception.ExceptionAndRollback;
import com.lazy.examsystem.common.exception.IllegalArgsException;
import com.lazy.examsystem.common.result.RestBean;
import org.springframework.http.HttpStatus;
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
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public RestBean<Integer> handleGeneralException(Exception e) {
        return RestBean.error(500, "服务器内部错误", 9999);
    }
}
