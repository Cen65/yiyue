package com.yiyue.model.req;

import jakarta.validation.constraints.*;
import java.time.LocalDateTime;

public record ResourceDowntimeReq(
    @NotNull LocalDateTime startAt,
    @NotNull LocalDateTime endAt,
    @NotBlank @Size(max = 200) String reason) {}
