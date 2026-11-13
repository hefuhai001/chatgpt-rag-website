package cn.pottercoding.service;

import cn.pottercoding.entity.KnowledgeBaseEntity;
import cn.pottercoding.model.KnowledgeBase;
import cn.pottercoding.repository.KnowledgeBaseRepository;
import cn.pottercoding.utils.MilvusUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KbServiceTest {

    @Mock
    private KnowledgeBaseRepository kbRepository;

    @Mock
    private DocumentRegistry documentRegistry;

    @Mock
    private MilvusUtil milvusUtil;

    private KbService kbService;

    @BeforeEach
    void setUp() {
        kbService = new KbService(kbRepository, documentRegistry, milvusUtil);
        ReflectionTestUtils.setField(kbService, "defaultVectorDim", 1024);
        ReflectionTestUtils.setField(kbService, "defaultEmbeddingModel", "text-embedding-v4");
    }

    @Test
    void create_buildsCollectionFromGeneratedId() {
        when(kbRepository.existsByName("产品手册")).thenReturn(false);

        KnowledgeBase created = kbService.create("产品手册", "说明书类");

        ArgumentCaptor<KnowledgeBaseEntity> captor = ArgumentCaptor.forClass(KnowledgeBaseEntity.class);
        verify(kbRepository).saveAndFlush(captor.capture());
        KnowledgeBaseEntity saved = captor.getValue();

        assertThat(saved.getName()).isEqualTo("产品手册");
        assertThat(saved.getCollectionName()).isEqualTo(MilvusUtil.collectionNameOf(saved.getId()));
        assertThat(saved.getEmbeddingModel()).isEqualTo("text-embedding-v4");
        assertThat(saved.getVectorDim()).isEqualTo(1024);
        verify(milvusUtil).ensureCollection(eq(saved.getCollectionName()), eq(1024));

        assertThat(created.id()).isEqualTo(saved.getId());
        assertThat(created.collectionName()).isEqualTo(saved.getCollectionName());
    }

    @Test
    void create_rejectsDuplicateNameWithoutTouchingMilvus() {
        when(kbRepository.existsByName("产品手册")).thenReturn(true);

        assertThatThrownBy(() -> kbService.create("产品手册", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("已存在");

        verify(milvusUtil, never()).ensureCollection(anyString(), anyInt());
        verify(kbRepository, never()).saveAndFlush(any());
    }

    @Test
    void create_rejectsBlankName() {
        assertThatThrownBy(() -> kbService.create("   ", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("不能为空");
    }

    @Test
    void create_dropsCollectionWhenSaveFails() {
        when(kbRepository.existsByName("产品手册")).thenReturn(false);
        when(kbRepository.saveAndFlush(any()))
                .thenThrow(new IllegalStateException("duplicate key"));

        assertThatThrownBy(() -> kbService.create("产品手册", null))
                .isInstanceOf(IllegalStateException.class);

        verify(milvusUtil).dropCollection(anyString());
    }

    @Test
    void delete_refusesToRemoveTheLastKnowledgeBase() {
        when(kbRepository.findById("kb-1")).thenReturn(Optional.of(kb("kb-1", "kb_1")));
        when(kbRepository.count()).thenReturn(1L);

        assertThatThrownBy(() -> kbService.delete("kb-1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("至少保留一个");

        verify(milvusUtil, never()).dropCollection(anyString());
    }

    @Test
    void delete_dropsCollectionAndDocumentRegistry() {
        when(kbRepository.findById("kb-1")).thenReturn(Optional.of(kb("kb-1", "kb_1")));
        when(kbRepository.count()).thenReturn(2L);

        kbService.delete("kb-1");

        verify(milvusUtil).dropCollection("kb_1");
        verify(documentRegistry).clear("kb-1");
        verify(kbRepository).deleteById("kb-1");
    }

    @Test
    void require_unknownIdIsRejected() {
        when(kbRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> kbService.require("missing"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("知识库不存在");
    }

    @Test
    void defaultKbId_fallsBackToFirstWhenBuiltInRemoved() {
        when(kbRepository.existsById(KbService.DEFAULT_KB_ID)).thenReturn(false);
        when(kbRepository.findAllByOrderByNameAsc()).thenReturn(List.of(kb("kb-2", "kb_2")));

        assertThat(kbService.defaultKbId()).isEqualTo("kb-2");
    }

    @Test
    void list_usesActualDocumentCount() {
        when(kbRepository.findAllByOrderByNameAsc()).thenReturn(List.of(kb("kb-1", "kb_1")));
        when(documentRegistry.count("kb-1")).thenReturn(5L);

        assertThat(kbService.list())
                .singleElement()
                .extracting(KnowledgeBase::docCount)
                .isEqualTo(5);
    }

    private static KnowledgeBaseEntity kb(String id, String collectionName) {
        KnowledgeBaseEntity entity = new KnowledgeBaseEntity();
        entity.setId(id);
        entity.setName("库-" + id);
        entity.setCollectionName(collectionName);
        entity.setEmbeddingModel("text-embedding-v4");
        entity.setVectorDim(1024);
        entity.setDescription("");
        return entity;
    }
}
