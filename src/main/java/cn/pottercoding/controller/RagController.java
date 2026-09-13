package cn.pottercoding.controller;

import cn.pottercoding.service.RagService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/rag")
@RequiredArgsConstructor
public class RagController {
    private final RagService ragService;

    /**
     * 初始化PDF数据（调用一次即可）
     * 参数：PDF文件本地路径，例如 D:/docs/spring-boot-doc.pdf
     */
    @GetMapping("/import")
    public String importDocument(@RequestParam("path") String pdfPath) {
        try {
            ragService.uploadPdfAndInitData(pdfPath);
            return "PDF初始化完成，文本已向量化存入Milvus！";
        } catch (Exception e) {
            return "初始化失败：" + e.getMessage();
        }
    }

    /**
     * RAG 问答接口
     */
    @RequestMapping(path = "/chat", method = RequestMethod.POST)
    public String chat(@RequestBody Map<String, Object> map) throws Exception {
        String message = map.get("question").toString();

        return ragService.ragChat(message);
    }
}
