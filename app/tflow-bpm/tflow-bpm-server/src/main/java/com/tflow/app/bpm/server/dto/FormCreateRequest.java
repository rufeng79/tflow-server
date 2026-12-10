package com.tflow.app.bpm.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class FormCreateRequest {

    @NotBlank(message = "{validation.formkey.notblank}")
    @Size(max = 50, message = "{validation.formkey.size}")
    @Pattern(regexp = "^[a-z0-9._-]+$", message = "{validation.formkey.pattern}")
    private String formKey;

    @NotBlank(message = "{validation.formname.notblank}")
    @Size(max = 100, message = "{validation.formname.size}")
    private String name;

    private String description;
}