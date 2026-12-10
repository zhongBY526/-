package com.intern.backed.workflow;

import java.util.List;

/** 公文工作流引擎接口：私有 Dify Workflow 与本地 langgraph4j 图两种实现可切换 */
public interface DocWorkflowEngine {
    DocWorkflowState run(String question, List<Long> kbIds);
}