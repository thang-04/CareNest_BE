package com.carenest.repository.account;

import com.carenest.entity.account.UserSignatureBook;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserSignatureBookRepository extends JpaRepository<UserSignatureBook, Long> {

    /** Khóa dòng tài khoản tới hết transaction: thêm, xóa, đổi mặc định của cùng một người chạy tuần tự. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from UserSignatureBook b where b.id = :userId")
    Optional<UserSignatureBook> lockById(@Param("userId") Long userId);
}
