package org.example.myselfblog.user.service;

import org.example.myselfblog.user.entity.User;
import org.example.myselfblog.user.request.*;

public interface UserService {

    Long login(LoginRequest request);

    boolean addUser(CreateUserRequest request);

    boolean updateUser(Long userId, UpdateUserRequest request);

    void changePassword(Long userId, ChangePasswordRequest request);

    void resetPassword(ResetPasswordRequest request);

    User getCurrentUser(Long userId);
}
