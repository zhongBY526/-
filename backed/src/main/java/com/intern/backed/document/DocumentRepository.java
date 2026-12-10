package com.intern.backed.document;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.intern.backed.entity.RagDocumentEntity;
import com.intern.backed.mapper.RagDocumentMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class DocumentRepository {
    private final RagDocumentMapper mapper;

    public DocumentRepository(RagDocumentMapper mapper) {
        this.mapper = mapper;
    }

    public long insert(long kbId, String fileName, String fileType, long fileSize, long uploadedBy) {
        RagDocumentEntity entity = new RagDocumentEntity();
        entity.setKbId(kbId);
        entity.setFileName(fileName);
        entity.setFileType(fileType);
        entity.setFileSize(fileSize);
        entity.setStatus(RagDocument.PROCESSING);
        entity.setUploadedBy(uploadedBy);
        entity.setChunkCount(0);
        mapper.insert(entity);
        return entity.getId();
    }

    public List<RagDocument> findByKbId(long kbId) {
        return mapper.selectList(Wrappers.<RagDocumentEntity>lambdaQuery()
                        .eq(RagDocumentEntity::getKbId, kbId)
                        .orderByDesc(RagDocumentEntity::getId))
                .stream().map(DocumentRepository::toDomain).toList();
    }

    public Optional<RagDocument> findById(long id) {
        return Optional.ofNullable(mapper.selectById(id)).map(DocumentRepository::toDomain);
    }

    public void markReady(long id, int chunkCount) {
        RagDocumentEntity entity = new RagDocumentEntity();
        entity.setId(id);
        entity.setStatus(RagDocument.READY);
        entity.setChunkCount(chunkCount);
        mapper.updateById(entity);
        // updateById 忽略 null 字段，清空 error_msg 需显式 set null
        mapper.update(null, Wrappers.<RagDocumentEntity>lambdaUpdate()
                .eq(RagDocumentEntity::getId, id)
                .set(RagDocumentEntity::getErrorMsg, null));
    }

    public void markFailed(long id, String errorMsg) {
        RagDocumentEntity entity = new RagDocumentEntity();
        entity.setId(id);
        entity.setStatus(RagDocument.FAILED);
        entity.setErrorMsg(errorMsg);
        mapper.updateById(entity);
    }

    public void deleteById(long id) {
        mapper.deleteById(id);
    }

    private static RagDocument toDomain(RagDocumentEntity e) {
        return new RagDocument(e.getId(), e.getKbId(), e.getFileName(), e.getFileType(),
                e.getFileSize(), e.getStatus(), e.getErrorMsg(),
                e.getChunkCount() == null ? 0 : e.getChunkCount(),
                e.getUploadedBy(), e.getCreatedAt());
    }
}