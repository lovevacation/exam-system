package com.lazy.examsystem.common.exception.handler;

import com.lazy.examsystem.common.exception.AccountBannedException;
import com.lazy.examsystem.common.exception.IllegalArgsException;
import com.lazy.examsystem.common.result.RestBean;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(IllegalArgsException.class)
    public RestBean<Integer> handleIllegalArgsException(IllegalArgsException e) {
        return RestBean.error(400, "不合法的参数", 1000);
    }
    @ExceptionHandler(UsernameNotFoundException.class)
    public RestBean<Integer> usernameNotFoundException(UsernameNotFoundException e){
        return RestBean.error(401,"账号或密码错误",1001);
    }
    @ExceptionHandler(AuthenticationException.class)
    public RestBean<Integer> authenticationException(AuthenticationException e){
        return RestBean.error(401,"账号或密码错误",1001);
    }
    @ExceptionHandler(AccountBannedException.class)
    public RestBean<Integer> accountBannedException(AccountBannedException e){
        return RestBean.error(403, "用户被封禁", 1002);
    }
    public RestBean<Integer> accessDeniedException(Exception e){
        return RestBean.error(403,"你无权访问", 1003);
    }
    public RestBean<Integer> loginException(Exception e){
        return RestBean.error(500,"服务器错误", 1004);
    }
}
