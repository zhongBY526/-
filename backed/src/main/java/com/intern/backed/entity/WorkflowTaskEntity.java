package com.intern.backed.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("workflow_task")
public class WorkflowTaskEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String question;
    private String kbIds;
    private String status;
    private String intent;
    private String draft;
    private String formatReport;
    private String sources;
    private String steps;
    private String confirmComment;
    private String errorMsg;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}