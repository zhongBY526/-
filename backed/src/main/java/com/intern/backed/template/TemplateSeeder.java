package com.intern.backed.template;

import com.intern.backed.auth.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/** 演示用种子模板，让模板管理页在干净环境里也有可操作数据 */
@Slf4j
@Component
public class TemplateSeeder implements CommandLineRunner {
    private final PromptTemplateRepository repository;
    private final UserRepository userRepository;

    public TemplateSeeder(PromptTemplateRepository repository, UserRepository userRepository) {
        this.repository = repository;
        this.userRepository = userRepository;
    }

    @Override
    public void run(String... args) {
        long adminId = userRepository.findByUsername("admin").map(u -> u.id()).orElse(1L);
        seed(adminId, "公文起草-通知", "WORKFLOW", """
                你是机关公文写作助手。请依据下面的资料起草一份{{doc_type}}。
                主题：{{topic}}
                主送机关：{{recipient}}
                可用资料：
                {{context}}
                要求：标题、主送、正文、落款、日期齐全；只依据资料，不臆造数据。""");
        seed(adminId, "公文要素抽取", "EXTRACT", """
                从下面公文中抽取要素，严格输出 JSON，不要输出解释或 Markdown 围栏。
                字段：doc_type、title、recipient、issuer、date。
                公文正文：
                {{text}}""");
    }

    private void seed(long adminId, String name, String scene, String content) {
        if (repository.existsByName(name)) {
            return;
        }
        String variables = String.join(",", PromptTemplateService.parseVariables(content));
        repository.insert(name, scene, content, variables, true, adminId);
        log.info("已创建种子提示词模板 {}，变量={}", name, variables);
    }
}