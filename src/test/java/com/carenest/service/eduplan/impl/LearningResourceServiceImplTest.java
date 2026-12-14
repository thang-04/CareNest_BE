package com.carenest.service.eduplan.impl;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.carenest.dto.eduplan.LearningResourceBinding;
import com.carenest.dto.eduplan.LearningResourceConfirmRequest;
import com.carenest.dto.eduplan.ResourceAttachRequest;
import com.carenest.dto.eduplan.ResourceOrderRequest;
import com.carenest.dto.organization.ClassroomInfoResponse;
import com.carenest.entity.eduplan.EduClassDoc;
import com.carenest.entity.eduplan.EduResourceAttachment;
import com.carenest.entity.eduplan.EduResourceItem;
import com.carenest.exception.GlobalException;
import com.carenest.integration.storage.FileStorage;
import com.carenest.repository.eduplan.EduResourceAttachmentRepository;
import com.carenest.repository.eduplan.EduResourceItemRepository;
import com.carenest.security.CurrentUser;
import com.carenest.service.eduplan.EduClassDocService;
import com.carenest.service.eduplan.ResourceLibraryService;
import com.carenest.service.organization.ClassroomService;
import com.carenest.service.organization.StaffAssignmentService;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.FileCategory;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class LearningResourceServiceImplTest {
    private static final String KEY = "dd_1_2_2026-09-07";
    private final EduClassDocService docs = mock(EduClassDocService.class);
    private final EduResourceAttachmentRepository attachments = mock(EduResourceAttachmentRepository.class);
    private final EduResourceItemRepository items = mock(EduResourceItemRepository.class);
    private final ResourceLibraryService library = mock(ResourceLibraryService.class);
    private final StaffAssignmentService assignments = mock(StaffAssignmentService.class);
    private final FileStorage storage = mock(FileStorage.class);
    private final ClassroomService classrooms = mock(ClassroomService.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final CurrentUser teacher = new CurrentUser(7L, "kc-7", "demo", "Demo", null, Set.of(CareNestRole.TEACHER));
    private EduClassDoc doc;
    private LearningResourceServiceImpl service;

    @BeforeEach
    void setUp() {
        when(transactions.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        service = new LearningResourceServiceImpl(
                docs, attachments, items, library, assignments, storage, Clock.systemUTC(), classrooms, transactions);
        // EDU-81: học liệu gắn kế hoạch giáo dục ngày
        doc = EduClassDoc.create(KEY, "day", 1L, 3L, 2L, LocalDate.of(2026, 9, 7), 7L);
        ReflectionTestUtils.setField(doc, "id", 8L);
        when(docs.requireDayAccess(teacher, KEY, true)).thenReturn(doc);
        when(docs.requireDayAccess(teacher, KEY, false)).thenReturn(doc);
        when(classrooms.findClassroomInfo(1L))
                .thenReturn(Optional.of(
                        new ClassroomInfoResponse(1L, "A1", 1L, 2L, null, null, null, 4L, List.of(), null, null)));
        when(attachments.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static EduResourceItem link(long id, long owner) {
        EduResourceItem item = EduResourceItem.link(
                owner, "Bé đi nhà trẻ", 4L, "https://www.youtube.com/watch?v=dQw4w9WgXcQ", Instant.now());
        ReflectionTestUtils.setField(item, "id", id);
        return item;
    }

    @Test
    void failedMetadataTransactionCleansOnlyUploadedObject() {
        when(storage.store(eq(FileCategory.LEARNING_RESOURCE), eq(8L), eq("demo.pdf"), any(), anyLong()))
                .thenReturn(new FileStorage.StoredFile("hoclieu/new-object", "application/pdf", 8));
        when(items.findByOwnerIdAndUploadRequestId(any(), any())).thenReturn(Optional.empty());
        when(library.createFileItem(any(), any(), any(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("test failure"));
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThatThrownBy(() -> service.upload(
                            teacher,
                            KEY,
                            new MockMultipartFile("file", "demo.pdf", "application/pdf", "%PDF-1.7".getBytes()),
                            new LearningResourceBinding("2026-09-08#goc", "Hoạt động góc"),
                            UUID.randomUUID()))
                    .isInstanceOf(DataIntegrityViolationException.class);
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            verify(storage).remove(FileCategory.LEARNING_RESOURCE, "hoclieu/new-object");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void confirmUploadPassesTitleAndReplaysSameKey() {
        UUID key = UUID.randomUUID();
        var request = new LearningResourceConfirmRequest(
                "up/abc.pdf", "demo.pdf", "Bài hát mùa thu", "2026-09-08#goc", "Hoạt động góc", null);
        EduResourceItem item = EduResourceItem.file(
                7L, "Bài hát mùa thu", 4L, "demo.pdf", "application/pdf", 8, "hoclieu/a", key, Instant.now());
        ReflectionTestUtils.setField(item, "id", 5L);
        when(storage.confirm(FileCategory.LEARNING_RESOURCE, 8L, "up/abc.pdf"))
                .thenReturn(new FileStorage.StoredFile("hoclieu/a", "application/pdf", 8));
        when(items.findByOwnerIdAndUploadRequestId(7L, key)).thenReturn(Optional.empty());
        when(library.createFileItem(any(), any(), any(), eq("demo.pdf"), eq("Bài hát mùa thu"), eq(key)))
                .thenReturn(item);
        TransactionSynchronizationManager.initSynchronization();
        try {
            assertThat(service.confirmUpload(teacher, KEY, request, key).title())
                    .isEqualTo("Bài hát mùa thu");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }

        // Gửi lại cùng khóa ⇒ trả dòng gắn cũ, không tạo học liệu mới
        var saved = EduResourceAttachment.of(8L, "2026-09-08#goc", "Hoạt động góc", 5L, 0, 7L, Instant.now());
        when(items.findByOwnerIdAndUploadRequestId(7L, key)).thenReturn(Optional.of(item));
        when(attachments.findAllByDayPlanIdAndActivityKey(8L, "2026-09-08#goc")).thenReturn(List.of(saved));
        assertThat(service.confirmUpload(teacher, KEY, request, key).itemId()).isEqualTo(5L);
        verify(library, times(1)).createFileItem(any(), any(), any(), any(), any(), any());
    }

    @Test
    void batchChecksOnceAndKeepsSelectionOrder() {
        String key = "2026-09-08#hoc";
        when(items.findAllById(List.of(6L, 5L))).thenReturn(List.of(link(5L, 7L), link(6L, 7L)));
        when(attachments.findAllByDayPlanIdAndActivityKey(8L, key))
                .thenReturn(List.of(EduResourceAttachment.of(8L, key, "Học", 4L, 0, 7L, Instant.now())));
        when(attachments.saveAllAndFlush(anyList())).thenAnswer(call -> {
            List<EduResourceAttachment> batch = call.getArgument(0);
            assertThat(batch).extracting(EduResourceAttachment::getSortOrder).containsExactly(1, 2);
            return batch;
        });
        var saved = service.attach(teacher, KEY, new ResourceAttachRequest(List.of(6L, 5L, 6L), key, "Học", null));
        assertThat(saved).extracting(r -> r.itemId()).containsExactly(6L, 5L);
        verify(items).findAllById(anyList());
        verify(attachments).findAllByDayPlanIdAndActivityKey(8L, key);
        verify(attachments).saveAllAndFlush(anyList());
        verify(attachments, never()).countByDayPlanIdAndActivityKey(any(), any());
        verify(attachments, never()).saveAndFlush(any());
        verify(library).tagAttachments(anyList(), any(), any());
    }

    @Test
    void batchRejectsForeignDuplicateAndOverflowBeforeWriting() {
        String key = "2026-09-08#hoc";
        var request = new ResourceAttachRequest(List.of(5L, 6L), key, "Học", null);
        when(items.findAllById(anyList())).thenReturn(List.of(link(5L, 7L), link(6L, 9L)));
        assertThatThrownBy(() -> service.attach(teacher, KEY, request))
                .extracting("apiCode")
                .isEqualTo(ApiCode.RESOURCE_ITEM_NOT_FOUND);
        when(items.findAllById(anyList())).thenReturn(List.of(link(5L, 7L), link(6L, 7L)));
        when(attachments.findAllByDayPlanIdAndActivityKey(8L, key))
                .thenReturn(List.of(EduResourceAttachment.of(8L, key, "Học", 6L, 0, 7L, Instant.now())));
        assertThatThrownBy(() -> service.attach(teacher, KEY, request))
                .extracting("apiCode")
                .isEqualTo(ApiCode.RESOURCE_ALREADY_ATTACHED);
        when(attachments.findAllByDayPlanIdAndActivityKey(8L, key))
                .thenReturn(java.util.Collections.nCopies(
                        19, EduResourceAttachment.of(8L, key, "Học", 4L, 0, 7L, Instant.now())));
        assertThatThrownBy(() -> service.attach(teacher, KEY, request))
                .extracting("apiCode")
                .isEqualTo(ApiCode.RESOURCE_SECTION_FULL);
        verify(attachments, never()).saveAllAndFlush(anyList());
    }

    @Test
    void attachCreatesOnlyReferenceToLibraryItem() {
        EduResourceItem item = link(5L, 7L);
        when(library.requireOwned(teacher, 5L)).thenReturn(item);
        var result = service.attach(
                teacher, KEY, new ResourceAttachRequest(List.of(5L), "2026-09-08#hoc", "Hoạt động học", null));
        // EDU-82: chỉ thêm dòng gắn, không tạo học liệu mới, không đụng kho tệp
        assertThat(result).singleElement().satisfies(r -> {
            assertThat(r.itemId()).isEqualTo(5L);
            assertThat(r.kind()).isEqualTo("LINK");
            assertThat(r.active()).isTrue();
        });
        verify(items, never()).save(any());
        verifyNoInteractions(storage);
    }

    @Test
    void attachSameItemTwiceInSectionRejected() {
        when(library.requireOwned(teacher, 5L)).thenReturn(link(5L, 7L));
        when(attachments.existsByDayPlanIdAndActivityKeyAndItemId(8L, "2026-09-08#hoc", 5L))
                .thenReturn(true);
        assertThatThrownBy(() -> service.attach(
                        teacher, KEY, new ResourceAttachRequest(List.of(5L), "2026-09-08#hoc", "Hoạt động học", null)))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.RESOURCE_ALREADY_ATTACHED);
    }

    @Test
    void sectionHoldsAtMostTwentyResources() {
        when(library.requireOwned(teacher, 5L)).thenReturn(link(5L, 7L));
        when(attachments.countByDayPlanIdAndActivityKey(8L, "2026-09-08#hoc")).thenReturn(20L);
        assertThatThrownBy(() -> service.attach(
                        teacher, KEY, new ResourceAttachRequest(List.of(5L), "2026-09-08#hoc", "Hoạt động học", null)))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.RESOURCE_SECTION_FULL);
    }

    @Test
    void detachRemovesOnlyThisAttachment() {
        EduResourceAttachment a =
                EduResourceAttachment.of(8L, "2026-09-08#hoc", "Hoạt động học", 5L, 0, 7L, Instant.now());
        ReflectionTestUtils.setField(a, "id", 30L);
        when(attachments.findByIdAndDayPlanId(30L, 8L)).thenReturn(Optional.of(a));
        service.detach(teacher, KEY, 30L);
        // EDU-85: học liệu trong kho và dòng gắn ở ngày khác còn nguyên
        verify(attachments).delete(a);
        verify(items, never()).delete(any());
        verifyNoInteractions(storage);
    }

    @Test
    void viewerOfPlanSeesAttachedLinkFromSomeoneElsesLibrary() {
        // EDU-86: học liệu trong kho riêng của người khác — người xem giáo án vẫn mở được
        EduResourceItem item = link(5L, 99L);
        EduResourceAttachment a =
                EduResourceAttachment.of(8L, "2026-09-08#hoc", "Hoạt động học", 5L, 0, 99L, Instant.now());
        ReflectionTestUtils.setField(a, "id", 30L);
        when(attachments.findByIdAndDayPlanId(30L, 8L)).thenReturn(Optional.of(a));
        when(items.findById(5L)).thenReturn(Optional.of(item));
        when(assignments.findHomeroomTeacherIds(any(), any())).thenReturn(Map.of());
        assertThat(service.contentUrl(teacher, KEY, 30L).url())
                .isEqualTo("https://www.youtube.com/watch?v=dQw4w9WgXcQ");
    }

    @Test
    void attachRejectsItemFromAnotherTeachersLibrary() {
        // FR-013: chỉ gắn học liệu trong kho của mình
        when(library.requireOwned(teacher, 5L)).thenThrow(GlobalException.of(ApiCode.RESOURCE_ITEM_NOT_FOUND));
        assertThatThrownBy(() -> service.attach(
                        teacher, KEY, new ResourceAttachRequest(List.of(5L), "2026-09-08#hoc", "Hoạt động học", null)))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.RESOURCE_ITEM_NOT_FOUND);
        verify(attachments, never()).saveAndFlush(any());
    }

    @Test
    void attachTagsTheNewAttachmentWithThemeAndSchoolYear() {
        when(library.requireOwned(teacher, 5L)).thenReturn(link(5L, 7L));
        when(attachments.saveAndFlush(any())).thenAnswer(i -> {
            EduResourceAttachment a = i.getArgument(0);
            ReflectionTestUtils.setField(a, "id", 40L);
            return a;
        });
        var tags = new com.carenest.dto.eduplan.ResourceTagsRequest(3L, "Trường mầm non", List.of(20L));
        service.attach(teacher, KEY, new ResourceAttachRequest(List.of(5L), "2026-09-08#hoc", "Hoạt động học", tags));
        // EDU-87: nhãn tự thêm gắn với dòng gắn vừa tạo, năm học của lớp (2)
        verify(library).tagAttachment(5L, 40L, 2L, tags);
    }

    private EduResourceAttachment row(long id, long itemId, int order) {
        EduResourceAttachment a =
                EduResourceAttachment.of(8L, "2026-09-08#hoc", "Hoạt động học", itemId, order, 7L, Instant.now());
        ReflectionTestUtils.setField(a, "id", id);
        return a;
    }

    @Test
    void reorderSetsPositionsInGivenOrder() {
        EduResourceAttachment a = row(30L, 5L, 0), b = row(31L, 6L, 1), c = row(32L, 7L, 2);
        when(attachments.findAllByDayPlanIdAndActivityKey(8L, "2026-09-08#hoc")).thenReturn(List.of(a, b, c));
        service.reorder(teacher, KEY, new ResourceOrderRequest("2026-09-08#hoc", List.of(32L, 30L, 31L)));
        assertThat(List.of(c.getSortOrder(), a.getSortOrder(), b.getSortOrder()))
                .containsExactly(0, 1, 2);
        verify(attachments).saveAllAndFlush(any());
    }

    @Test
    void reorderRejectsStaleList() {
        // EDU-82: người khác vừa gắn thêm ⇒ danh sách gửi lên thiếu một dòng
        when(attachments.findAllByDayPlanIdAndActivityKey(8L, "2026-09-08#hoc"))
                .thenReturn(List.of(row(30L, 5L, 0), row(31L, 6L, 1)));
        assertThatThrownBy(
                        () -> service.reorder(teacher, KEY, new ResourceOrderRequest("2026-09-08#hoc", List.of(30L))))
                .isInstanceOf(GlobalException.class)
                .extracting("apiCode")
                .isEqualTo(ApiCode.RESOURCE_ORDER_STALE);
        verify(attachments, never()).saveAllAndFlush(any());
    }
}
