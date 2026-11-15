package org.example.myselfblog.user.request;

import lombok.Data;

@Data
public class ResetPasswordRequest {

    private String email;

    private String emailCode;

    private String newPassword;

    private String confirmPassword;
}
