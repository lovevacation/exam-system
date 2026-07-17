package com.lazy.examsystem.pojo.vo;

import com.baomidou.mybatisplus.annotation.TableName;
import com.lazy.examsystem.pojo.enums.ExamStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@TableName("exam")
public class ExamSummary {
    private Long id;
    private String title;
    private ExamStatus status;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer duration;
}
