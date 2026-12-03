package com.tide.module.ai.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 发送消息入参。 */
@Data
public class ChatSendDTO {

    @NotBlank(message = "消息不能为空")
    @Size(max = 2000, message = "单条消息最多 2000 字")
    private String message;
}
