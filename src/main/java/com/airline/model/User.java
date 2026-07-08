package com.airline.model;

import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;

@Getter
@Builder
public class User {
    private final String id;
    private final String name;
    private final String email;
    private final String phone;          // optional — may be null
    private final LocalDateTime createdAt;
}