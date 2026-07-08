package com.airline.dto;

import lombok.Builder;
import lombok.Getter;
import lombok.extern.jackson.Jacksonized;

@Getter
@Builder
@Jacksonized
public class UserRequest {
    private final String name;
    private final String email;
    private final String phone;   // optional
}