package com.intern.backed.workflow;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.intern.backed.common.PageResult;
import com.intern.backed.entity.WorkflowTaskEntity;
import com.intern.backed.mapper.WorkflowTaskMapper;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

@Repository
public class WorkflowTaskRepository {
    private final WorkflowTaskMapper mapper;

    public WorkflowTaskRepository(WorkflowTaskMapper mapper) {
        this.mapper = mapper;
    }

    public long insert(String question, List<Long> kbIds, long userId) {
        WorkflowTaskEntity entity = new WorkflowTaskEntity();
        entity.setQuestion(question);
        entity.setKbIds(String.join(",", kbIds.stream().map(String::valueOf).toList()));
        entity.setStatus(WorkflowTask.RUNNING);
        entity.setIntent("");
        entity.setConfirmComment("");
        entity.setCreatedBy(userId);
        mapper.insert(entity);
        return entity.getId();
    }

    public Optional<WorkflowTask> findById(long id) {
        return Optional.ofNullable(mapper.selectById(id)).map(WorkflowTaskRepository::toDomain);
    }

    public List<WorkflowTask> listByUser(long userId, boolean admin) {
        return mapper.selectList(Wrappers.<WorkflowTaskEntity>lambdaQuery()
                        .eq(!admin, WorkflowTaskEntity::getCreatedBy, userId)
                        .orderByDesc(WorkflowTaskEntity::getId)
                        .last("LIMIT 100"))
                .stream().map(WorkflowTaskRepository::toDomain).toList();
    }

    /** 分页 + 条件查询：非管理员只能看自己的任务；status 精确匹配，keyword 模糊匹配问题 */
    public PageResult<WorkflowTask> pageByUser(long userId, boolean admin, String status,
                                               String keyword, long page, long size) {
        Page<WorkflowTaskEntity> p = new Page<>(page, size);
        mapper.selectPage(p, Wrappers.<WorkflowTaskEntity>lambdaQuery()
                .eq(!admin, WorkflowTaskEntity::getCreatedBy, userId)
                .eq(status != null && !status.isBlank(), WorkflowTaskEntity::getStatus, status)
                .like(keyword != null && !keyword.isBlank(), WorkflowTaskEntity::getQuestion, keyword)
                .orderByDesc(WorkflowTaskEntity::getId));
        return PageResult.of(p, p.getRecords().stream().map(WorkflowTaskRepository::toDomain).toList());
    }

    /** 图执行完成后一次性落结果（成功→PENDING_CONFIRM，失败→FAILED） */
    public void saveResult(long id, String status, String intent, String draft,
                           String formatReport, String sources, String steps, String errorMsg) {
        mapper.update(null, Wrappers.<WorkflowTaskEntity>lambdaUpdate()
                .eq(WorkflowTaskEntity::getId, id)
                .set(WorkflowTaskEntity::getStatus, status)
                .set(WorkflowTaskEntity::getIntent, intent)
                .set(WorkflowTaskEntity::getDraft, draft)
                .set(WorkflowTaskEntity::getFormatReport, formatReport)
                .set(WorkflowTaskEntity::getSources, sources)
                .set(WorkflowTaskEntity::getSteps, steps)
                .set(WorkflowTaskEntity::getErrorMsg, errorMsg)
                .set(WorkflowTaskEntity::getUpdatedAt, LocalDateTime.now()));
    }

    /** 人工确认/驳回/导出等状态迁移，带乐观前置状态校验，返回是否迁移成功 */
    public boolean transition(long id, String fromStatus, String toStatus, String comment) {
        int rows = mapper.update(null, Wrappers.<WorkflowTaskEntity>lambdaUpdate()
                .eq(WorkflowTaskEntity::getId, id)
                .eq(WorkflowTaskEntity::getStatus, fromStatus)
                .set(WorkflowTaskEntity::getStatus, toStatus)
                .set(WorkflowTaskEntity::getConfirmComment, comment == null ? "" : comment)
                .set(WorkflowTaskEntity::getUpdatedAt, LocalDateTime.now()));
        return rows > 0;
    }

    /** 重跑：REJECTED/FAILED 回到 RUNNING，清空上一轮结果 */
    public boolean resetForRetry(long id) {
        int rows = mapper.update(null, Wrappers.<WorkflowTaskEntity>lambdaUpdate()
                .eq(WorkflowTaskEntity::getId, id)
                .in(WorkflowTaskEntity::getStatus, WorkflowTask.REJECTED, WorkflowTask.FAILED)
                .set(WorkflowTaskEntity::getStatus, WorkflowTask.RUNNING)
                .set(WorkflowTaskEntity::getIntent, "")
                .set(WorkflowTaskEntity::getDraft, "")
                .set(WorkflowTaskEntity::getFormatReport, "")
                .set(WorkflowTaskEntity::getSources, "")
                .set(WorkflowTaskEntity::getSteps, "")
                .set(WorkflowTaskEntity::getErrorMsg, null)
                .set(WorkflowTaskEntity::getUpdatedAt, LocalDateTime.now()));
        return rows > 0;
    }

    private static WorkflowTask toDomain(WorkflowTaskEntity e) {
        String kbIds = e.getKbIds() == null ? "" : e.getKbIds();
        return new WorkflowTask(
                e.getId(),
                e.getQuestion(),
                kbIds.isBlank() ? List.of()
                        : Arrays.stream(kbIds.split(",")).map(Long::valueOf).toList(),
                e.getStatus(),
                nullToEmpty(e.getIntent()),
                nullToEmpty(e.getDraft()),
                nullToEmpty(e.getFormatReport()),
                nullToEmpty(e.getSources()),
                nullToEmpty(e.getSteps()),
                nullToEmpty(e.getConfirmComment()),
                e.getErrorMsg(),
                e.getCreatedBy(),
                e.getCreatedAt(),
                e.getUpdatedAt());
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}