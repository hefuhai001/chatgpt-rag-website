package cn.pottercoding;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@Slf4j
@SpringBootApplication
public class RagDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(RagDemoApplication.class, args);
        log.info("=================================");
        log.info("🚀 RAG问答系统启动成功！");
        log.info("📝 文档导入: POST http://localhost:8080/api/rag/documents");
        log.info("💬 问答接口: POST http://localhost:8080/api/rag/chat/stream");
        log.info("=================================");
    }
}
