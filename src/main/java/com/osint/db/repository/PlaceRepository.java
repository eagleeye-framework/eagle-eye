package com.osint.db.repository;

import com.osint.db.model.Place;
import com.osint.geography.AdminKey;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for geographic registry entries keyed by geographic ID. */
public interface PlaceRepository extends MongoRepository<Place, String> {
    Optional<Place> findByAdminKey(AdminKey adminKey);
}
