package org.example.myselfblog.common.exception;

public class EmailCodeMismatchException extends BusinessException {

    public EmailCodeMismatchException() {
        super(400, "邮箱验证码不正确");
    }
}
