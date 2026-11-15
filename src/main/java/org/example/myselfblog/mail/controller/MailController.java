package org.example.myselfblog.mail.controller;

import org.example.myselfblog.common.response.Result;
import org.example.myselfblog.mail.service.EmailCodeService;
import org.example.myselfblog.mail.service.ResetEmailCodeService;
import org.example.myselfblog.user.request.SendEmailCodeRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/sendMail")
public class MailController {

    @Autowired
    private EmailCodeService emailCodeService;

    @Autowired
    private ResetEmailCodeService resetEmailCodeService;

    @PostMapping("/code")
    public Result<Void> sendCode(@RequestBody SendEmailCodeRequest request) {
        emailCodeService.sendCode(request.getEmail());

        return new Result<>(true, "验证码已发送，请查收", null);
    }

    @PostMapping("/reset")
    public Result<Void> sendResetCode(@RequestBody SendEmailCodeRequest request) {
        resetEmailCodeService.sendCode(request.getEmail());

        return new Result<>(true,
                "若该邮箱已绑定账号，重置验证码将发送到邮箱，请查收", null);
    }
}
