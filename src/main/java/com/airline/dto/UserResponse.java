package com.airline.dto;

import java.time.LocalDateTime;

public record UserResponse(
        String id,
        String name,
        String email,
        String phone,
        LocalDateTime createdAt
) {}