package com.tide.module.assessment.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** 开始一次测评。只有量表编码是必需的 */
@Data
public class StartAssessmentDTO {

    @NotBlank(message = "请选择量表")
    private String scaleCode;
}
