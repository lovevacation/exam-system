package com.lazy.examsystem.pojo.entity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 选择题选项值对象（嵌入 ChoiceQuestion.options JSON 中）
 * <pre>
 *   [{"id":1,"text":"选项内容"}, {"id":2,"text":"选项内容"}, ...]
 * </pre>
 * id 题内唯一从 1 递增，label（A/B/C/D）由前端按序生成
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Option {
    private Integer id;
    private String text;
}
