package cn.pottercoding.service;

import cn.pottercoding.model.DocumentMeta;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 已入库文档的元数据登记表，持久化到本地 JSON 文件（data/documents.json）。
 * Milvus 只存向量和文本，无法直接列出"有哪些文档"，因此单独维护这份登记表。
 */
@Component
public class DocumentRegistry {

    private static final Path STORE = Path.of("data", "documents.json");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<String, DocumentMeta> documents = new LinkedHashMap<>();

    @PostConstruct
    public synchronized void load() {
        if (!Files.exists(STORE)) {
            return;
        }
        try {
            List<DocumentMeta> saved = objectMapper.readValue(STORE.toFile(), new TypeReference<>() {
            });
            saved.forEach(doc -> documents.put(doc.id(), doc));
        } catch (IOException e) {
            throw new UncheckedIOException("读取文档登记表失败: " + STORE.toAbsolutePath(), e);
        }
    }

    /**
     * 按上传时间倒序返回全部文档
     */
    public synchronized List<DocumentMeta> list() {
        return documents.values().stream()
                .sorted(Comparator.comparing(DocumentMeta::uploadedAt).reversed())
                .toList();
    }

    public synchronized Optional<DocumentMeta> find(String id) {
        return Optional.ofNullable(documents.get(id));
    }

    /**
     * 按文件名查找（用于"同名文件重复上传时覆盖"）
     */
    public synchronized Optional<DocumentMeta> findByFileName(String fileName) {
        return documents.values().stream()
                .filter(doc -> doc.fileName().equals(fileName))
                .findFirst();
    }

    public synchronized void add(DocumentMeta meta) {
        documents.put(meta.id(), meta);
        save();
    }

    public synchronized boolean remove(String id) {
        boolean removed = documents.remove(id) != null;
        if (removed) {
            save();
        }
        return removed;
    }

    public synchronized void clear() {
        documents.clear();
        save();
    }

    private void save() {
        try {
            Files.createDirectories(STORE.getParent());
            objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(STORE.toFile(), new ArrayList<>(documents.values()));
        } catch (IOException e) {
            throw new UncheckedIOException("写入文档登记表失败: " + STORE.toAbsolutePath(), e);
        }
    }
}
