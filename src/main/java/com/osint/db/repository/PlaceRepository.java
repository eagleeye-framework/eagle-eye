package com.osint.db.repository;

import com.osint.db.model.Place;
import com.osint.geography.AdminKey;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

/** Persistence for geographic registry entries keyed by geographic ID. */
public interface PlaceRepository extends MongoRepository<Place, String> {
    Optional<Place> findByAdminKey(AdminKey adminKey);

    /** Case-insensitive partial match on name or aliases; quote user input with Pattern.quote. */
    @Query("{ '$or': [ { 'name': { '$regex': ?0, '$options': 'i' } }, "
            + "{ 'aliases': { '$regex': ?0, '$options': 'i' } } ] }")
    List<Place> searchByNameOrAliases(String literalPattern, Pageable pageable);
}
