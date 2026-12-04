package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import com.sanitaryware.crm.entity.User.UserRole;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    Optional<User> findByUsernameIgnoreCase(String username);
    Optional<User> findByEmailIgnoreCase(String email);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    boolean existsByUsernameIgnoreCase(String username);
    boolean existsByEmailIgnoreCase(String email);
    Optional<User> findByIdAndStoreId(Long id, Long storeId);
    List<User> findByStoreId(Long storeId, org.springframework.data.domain.Sort sort);
    long countByRole(UserRole role);
    long countByStoreId(Long storeId);
    long countByRoleAndIsActiveTrue(UserRole role);

    interface StoreUserCount {
        Long getStoreId();
        Long getCount();
    }

    @Query("select user.storeId as storeId, count(user) as count from User user where user.storeId is not null group by user.storeId")
    List<StoreUserCount> countUsersGroupedByStoreId();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.role = :role and user.isActive = true order by user.id")
    List<User> findActiveByRoleForUpdate(@org.springframework.data.repository.query.Param("role") UserRole role);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from User user where user.storeId = :storeId and user.role = :role and user.isActive = true order by user.id")
    List<User> findActiveByStoreIdAndRoleForUpdate(@org.springframework.data.repository.query.Param("storeId") Long storeId,
                                                   @org.springframework.data.repository.query.Param("role") UserRole role);
}
