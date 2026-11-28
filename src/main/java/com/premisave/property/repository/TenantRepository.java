package com.premisave.property.repository;

import com.premisave.property.entity.Tenant;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TenantRepository extends MongoRepository<Tenant, String> {

    Optional<Tenant> findByUserId(String userId);

    Optional<Tenant> findByEmail(String email);

    List<Tenant> findByUserIdIn(java.util.Collection<String> userIds);

    List<Tenant> findTop10ByFullNameContainingIgnoreCaseOrEmailContainingIgnoreCaseOrPhoneNumberContaining(
            String name, String email, String phone);
}
