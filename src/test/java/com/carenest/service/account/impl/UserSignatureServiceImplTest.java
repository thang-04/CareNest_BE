package com.carenest.service.account.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.carenest.dto.account.UserSignatureResponse;
import com.carenest.dto.common.ImageContent;
import com.carenest.entity.account.UserSignature;
import com.carenest.entity.account.UserSignatureBook;
import com.carenest.exception.GlobalException;
import com.carenest.integration.storage.FileStorage;
import com.carenest.repository.account.UserSignatureBookRepository;
import com.carenest.security.CurrentUser;
import com.carenest.security.TestPermissions;
import com.carenest.utils.ApiCode;
import com.carenest.utils.enums.CareNestRole;
import com.carenest.utils.enums.FileCategory;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.BeanUtils;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class UserSignatureServiceImplTest {
    private static final Instant NOW = Instant.parse("2026-11-10T01:00:00Z");
    private static final CurrentUser PHT = TestPermissions.userWithDefaults(7L, CareNestRole.VICE_PRINCIPAL);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};
    private static final byte[] JPG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
    private static final byte[] WEBP = {'R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P'};

    @Mock
    private UserSignatureBookRepository repository;

    @Mock
    private FileStorage storage;

    private UserSignatureServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new UserSignatureServiceImpl(repository, storage, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "ky.png", "image/png", content);
    }

    private static UserSignature signature(long id, boolean isDefault) {
        return UserSignature.of(id, "00000000-0000-0000-0000-00000000000" + id, "image/png", 10, isDefault, NOW);
    }

    private static UserSignatureBook book(UserSignature... signatures) {
        UserSignatureBook book = BeanUtils.instantiateClass(UserSignatureBook.class);
        ReflectionTestUtils.setField(book, "id", 7L);
        ReflectionTestUtils.setField(book, "signatures", List.of(signatures));
        return book;
    }

    private static FileStorage.StoredFile stored(String key) {
        return new FileStorage.StoredFile(key, "image/png", 12);
    }

    private static void assertApiCode(Throwable thrown, ApiCode expected) {
        assertThat(thrown).isInstanceOf(GlobalException.class);
        assertThat(((GlobalException) thrown).getApiCode()).isEqualTo(expected);
    }

    @Test
    @DisplayName("SIG-01: ảnh đầu tiên của tài khoản tự thành mặc định, ảnh lưu qua kho tệp")
    void firstSignatureBecomesDefault() {
        UserSignatureBook book = book();
        when(repository.lockById(7L)).thenReturn(Optional.of(book));
        when(storage.store(eq(FileCategory.USER_SIGNATURE), eq(7L), any(byte[].class)))
                .thenReturn(stored("11111111-1111-1111-1111-111111111111"));

        UserSignatureResponse saved = service.upload(PHT, file(PNG), false);

        assertThat(saved.isDefault()).isTrue();
        assertThat(saved.contentType()).isEqualTo("image/png");
        assertThat(book.mine()).hasSize(1);
        verify(repository).saveAndFlush(book);
    }

    @Test
    @DisplayName("SIG-01: ảnh sau không đè mặc định, trừ khi đặt mặc định")
    void laterSignatureKeepsDefaultUnlessAsked() {
        UserSignatureBook book = book(signature(1, true), signature(2, false));
        when(repository.lockById(7L)).thenReturn(Optional.of(book));
        when(storage.store(eq(FileCategory.USER_SIGNATURE), eq(7L), any(byte[].class)))
                .thenReturn(stored("22222222-2222-2222-2222-222222222222"));

        UserSignatureResponse kept = service.upload(PHT, file(JPG), false);
        assertThat(kept.isDefault()).isFalse();
        assertThat(kept.id()).isEqualTo(3L);
        assertThat(book.find(1L).orElseThrow().defaultSignature()).isTrue();

        assertThat(service.upload(PHT, file(PNG), true).isDefault()).isTrue();
        assertThat(book.mine()).filteredOn(UserSignature::defaultSignature).hasSize(1);
        assertThat(book.find(1L).orElseThrow().defaultSignature()).isFalse();
    }

    @Test
    @DisplayName("SIG-01: tệp rỗng hoặc vượt giới hạn của kho bị từ chối trước khi lưu (định dạng kiểm ở FileStorage)")
    void rejectsEmptyAndOversize() {
        assertApiCode(catchThrowable(() -> service.upload(PHT, file(new byte[0]), false)), ApiCode.SIGNATURE_INVALID);
        doThrow(GlobalException.of(ApiCode.FILE_TOO_LARGE, " (tối đa 2 MB)"))
                .when(storage)
                .checkSize(eq(FileCategory.USER_SIGNATURE), isNull(), anyLong());
        assertApiCode(catchThrowable(() -> service.upload(PHT, file(WEBP), false)), ApiCode.FILE_TOO_LARGE);
        verify(storage, never()).store(any(), any(), any(byte[].class));
    }

    @Test
    @DisplayName("SIG-01: tối đa 5 chữ ký mỗi tài khoản")
    void rejectsSixthSignature() {
        when(repository.lockById(7L))
                .thenReturn(Optional.of(book(
                        signature(1, true),
                        signature(2, false),
                        signature(3, false),
                        signature(4, false),
                        signature(5, false))));

        assertApiCode(catchThrowable(() -> service.upload(PHT, file(PNG), false)), ApiCode.SIGNATURE_LIMIT_REACHED);
        verify(storage, never()).store(any(), any(), any(byte[].class));
    }

    @Test
    @DisplayName("SIG-01: lưu DB lỗi thì dọn tệp vừa tải")
    void removesFileWhenSaveFails() {
        when(repository.lockById(7L)).thenReturn(Optional.of(book(signature(1, true))));
        when(storage.store(eq(FileCategory.USER_SIGNATURE), eq(7L), any(byte[].class)))
                .thenReturn(stored("33333333-3333-3333-3333-333333333333"));
        when(repository.saveAndFlush(any(UserSignatureBook.class))).thenThrow(new IllegalStateException("db"));

        assertThatThrownBy(() -> service.upload(PHT, file(PNG), false)).isInstanceOf(IllegalStateException.class);
        verify(storage).removeQuietly(FileCategory.USER_SIGNATURE, "33333333-3333-3333-3333-333333333333");
    }

    @Test
    @DisplayName("SIG-01: đổi mặc định chỉ cho ảnh của chính mình")
    void setDefaultOnlyForOwnSignature() {
        UserSignatureBook book = book(signature(1, true), signature(2, false));
        when(repository.lockById(7L)).thenReturn(Optional.of(book));

        assertThat(service.setDefault(PHT, 2L).isDefault()).isTrue();
        assertThat(book.find(1L).orElseThrow().defaultSignature()).isFalse();
        assertApiCode(catchThrowable(() -> service.setDefault(PHT, 9L)), ApiCode.SIGNATURE_NOT_FOUND);
    }

    @Test
    @DisplayName("SIG-01: xóa ảnh mặc định thì ảnh mới nhất còn lại thành mặc định")
    void deletingDefaultPromotesNext() {
        UserSignature current = signature(1, true);
        UserSignatureBook book = book(current, signature(2, false), signature(3, false));
        when(repository.lockById(7L)).thenReturn(Optional.of(book));

        service.delete(PHT, 1L);

        assertThat(book.find(1L)).isEmpty();
        assertThat(book.find(3L).orElseThrow().defaultSignature()).isTrue();
        assertThat(book.find(2L).orElseThrow().defaultSignature()).isFalse();
        // Không có giao dịch thật trong test đơn vị nên tệp được xóa ngay
        verify(storage).removeQuietly(FileCategory.USER_SIGNATURE, current.storageKey());
    }

    @Test
    @DisplayName("SIG-01: ảnh của người khác hoặc không tồn tại đều báo không tìm thấy, không trả nội dung")
    void contentOnlyForOwner() {
        UserSignature mine = signature(1, true);
        when(repository.findById(7L)).thenReturn(Optional.of(book(mine)));
        when(storage.loadBytes(FileCategory.USER_SIGNATURE, mine.storageKey())).thenReturn(PNG);

        ImageContent image = service.getContent(PHT, 1L);

        assertThat(image.content()).isEqualTo(PNG);
        assertThat(image.contentType()).isEqualTo("image/png");
        assertApiCode(catchThrowable(() -> service.getContent(PHT, 5L)), ApiCode.SIGNATURE_NOT_FOUND);
        verify(storage, never()).loadBytes(any(), eq("99999999-9999-9999-9999-999999999999"));
    }

    private static Throwable catchThrowable(Runnable action) {
        try {
            action.run();
            return null;
        } catch (RuntimeException ex) {
            return ex;
        }
    }
}
