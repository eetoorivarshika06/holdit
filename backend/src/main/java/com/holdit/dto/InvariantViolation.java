package com.holdit.dto;

public record InvariantViolation(String rule, String expected, String actual, String message) {
}
