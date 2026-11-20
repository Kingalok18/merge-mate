package com.mergemate.dto;

import com.mergemate.entity.User;

public record UserDto(Long id, String login, String name, String email, String avatarUrl) {

    public static UserDto from(User u) {
        return new UserDto(u.getId(), u.getLogin(), u.getName(), u.getEmail(), u.getAvatarUrl());
    }
}
