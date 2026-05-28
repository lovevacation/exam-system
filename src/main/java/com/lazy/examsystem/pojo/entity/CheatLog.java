package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.CheatType;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("cheat_log")
public class CheatLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long submissionId;
    private CheatType type;
    private String detail;
    private LocalDateTime occurredAt;
    private LocalDateTime createdAt;
}
