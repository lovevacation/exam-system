package com.lazy.examsystem.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("student")
public class Student {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long accountId;
    private String studentNo;
    private String name;
    private String email;
    private String phone;
    private Long clazzId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
