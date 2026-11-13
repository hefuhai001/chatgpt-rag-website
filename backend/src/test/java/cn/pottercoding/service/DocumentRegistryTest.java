package cn.pottercoding.service;

import cn.pottercoding.entity.DocumentEntity;
import cn.pottercoding.model.DocumentMeta;
import cn.pottercoding.repository.DocumentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentRegistryTest {

    @Mock
    private DocumentRepository documentRepository;

    @InjectMocks
    private DocumentRegistry documentRegistry;

    @Test
    void list_mapsEntityToModelWithinOneKnowledgeBase() {
        when(documentRepository.findByKbIdOrderByUploadedAtDesc("kb-1"))
                .thenReturn(List.of(entity("d-1", "kb-1", "manual.pdf")));

        List<DocumentMeta> docs = documentRegistry.list("kb-1");

        assertThat(docs).singleElement().satisfies(doc -> {
            assertThat(doc.id()).isEqualTo("d-1");
            assertThat(doc.kbId()).isEqualTo("kb-1");
            assertThat(doc.fileName()).isEqualTo("manual.pdf");
            assertThat(doc.chunkCount()).isEqualTo(3);
            assertThat(doc.sizeBytes()).isEqualTo(2048L);
            assertThat(doc.uploadedAt()).isNotNull();
        });
    }

    @Test
    void listAll_readsEveryKnowledgeBase() {
        when(documentRepository.findAllByOrderByUploadedAtDesc())
                .thenReturn(List.of(entity("d-1", "kb-1", "a.pdf"), entity("d-2", "kb-2", "b.pdf")));

        assertThat(documentRegistry.listAll())
                .extracting(DocumentMeta::kbId)
                .containsExactly("kb-1", "kb-2");
    }

    @Test
    void find_returnsEmptyWhenMissing() {
        when(documentRepository.findById("missing")).thenReturn(Optional.empty());

        assertThat(documentRegistry.find("missing")).isEmpty();
    }

    @Test
    void findByFileName_isScopedToKnowledgeBase() {
        when(documentRepository.findFirstByKbIdAndFileNameOrderByUploadedAtDesc("kb-1", "manual.pdf"))
                .thenReturn(Optional.of(entity("d-1", "kb-1", "manual.pdf")));

        assertThat(documentRegistry.findByFileName("kb-1", "manual.pdf"))
                .isPresent()
                .get()
                .extracting(DocumentMeta::id)
                .isEqualTo("d-1");
    }

    @Test
    void add_mapsModelToEntity() {
        DocumentMeta meta = new DocumentMeta(
                "d-2", "kb-1", "guide.pdf", 5, 4096L, "2026-11-08T22:57:55.360+08:00");

        documentRegistry.add(meta);

        ArgumentCaptor<DocumentEntity> captor = ArgumentCaptor.forClass(DocumentEntity.class);
        verify(documentRepository).save(captor.capture());
        DocumentEntity saved = captor.getValue();
        assertThat(saved.getId()).isEqualTo("d-2");
        assertThat(saved.getKbId()).isEqualTo("kb-1");
        assertThat(saved.getFileName()).isEqualTo("guide.pdf");
        assertThat(saved.getChunkCount()).isEqualTo(5);
        assertThat(saved.getSizeBytes()).isEqualTo(4096L);
        assertThat(saved.getUploadedAt()).isNotNull();
    }

    @Test
    void remove_returnsFalseWhenMissing() {
        when(documentRepository.existsById("missing")).thenReturn(false);

        assertThat(documentRegistry.remove("missing")).isFalse();
        verify(documentRepository, never()).deleteById(any());
    }

    @Test
    void remove_deletesWhenExists() {
        when(documentRepository.existsById("d-1")).thenReturn(true);

        assertThat(documentRegistry.remove("d-1")).isTrue();
        verify(documentRepository).deleteById("d-1");
    }

    @Test
    void clear_deletesOnlyGivenKnowledgeBase() {
        documentRegistry.clear("kb-1");

        verify(documentRepository).deleteByKbId("kb-1");
    }

    @Test
    void count_delegatesToRepository() {
        when(documentRepository.countByKbId("kb-1")).thenReturn(7L);

        assertThat(documentRegistry.count("kb-1")).isEqualTo(7L);
    }

    private static DocumentEntity entity(String id, String kbId, String fileName) {
        DocumentEntity entity = new DocumentEntity();
        entity.setId(id);
        entity.setKbId(kbId);
        entity.setFileName(fileName);
        entity.setChunkCount(3);
        entity.setSizeBytes(2048L);
        entity.setUploadedAt(LocalDateTime.now());
        return entity;
    }
}
