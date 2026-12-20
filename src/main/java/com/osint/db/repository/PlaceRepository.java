package com.osint.db.repository;

import com.osint.db.model.Place;
import com.osint.geography.AdminKey;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.data.domain.Sort;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

/** Persistence for geographic registry entries keyed by geographic ID. */
public interface PlaceRepository extends MongoRepository<Place, String> {
    Optional<Place> findByAdminKey(AdminKey adminKey);

    /** Exact locality names or aliases, using a quoted and anchored case-insensitive pattern. */
    @Query("{ 'placeType': 'LOCALITY', '$or': [ { 'name': { '$regex': ?0, '$options': 'i' } }, "
            + "{ 'aliases': { '$regex': ?0, '$options': 'i' } } ] }")
    List<Place> searchByNameOrAliases(String exactPattern);

    /** Close the cursor after resolving a bounded set of exact-name/alias candidates. */
    @Query("{ 'countryCode': ?0, 'placeType': ?1, '$or': [ { 'name': { '$regex': ?2, '$options': 'i' } }, "
            + "{ 'aliases': { '$regex': ?2, '$options': 'i' } } ] }")
    Stream<Place> streamForLookup(String countryCode, com.osint.db.model.PlaceType type, String exactPattern, Sort sort);
}
