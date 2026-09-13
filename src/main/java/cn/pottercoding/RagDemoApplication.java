package cn.pottercoding;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.function.context.config.ContextFunctionCatalogAutoConfiguration;

@Slf4j
@SpringBootApplication(exclude = {
        ContextFunctionCatalogAutoConfiguration.class
})
public class RagDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagDemoApplication.class, args);
        log.info("=================================");
        log.info("🚀 RAG问答系统启动成功！");
        log.info("📝 文档导入: http://localhost:8080/api/rag/import");
        log.info("💬 问答接口: http://localhost:8080/api/rag/chat");
        log.info("=================================");
    }
}
