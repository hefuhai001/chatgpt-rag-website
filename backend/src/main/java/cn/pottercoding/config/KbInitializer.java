package cn.pottercoding.config;

import cn.pottercoding.service.KbService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时保证「默认知识库」存在。
 * <p>
 * 老库升级后 {@code rag_knowledge_base} 是空的，而 {@code rag_document} 里的存量数据都指向
 * {@code kb-default}，因此必须先补登记再提供服务。集合本身按需懒加载，不在启动时创建。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KbInitializer implements ApplicationRunner {

    private final KbService kbService;

    @Override
    public void run(ApplicationArguments args) {
        kbService.ensureDefaultKnowledgeBase();
        log.info("知识库初始化完成，共 {} 个知识库", kbService.list().size());
    }
}
