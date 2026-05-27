package com.example.paperkg.repository;

import com.example.paperkg.model.Venue;
import org.springframework.data.neo4j.repository.Neo4jRepository;

import java.util.Optional;

public interface VenueRepository extends Neo4jRepository<Venue, Long> {

    Optional<Venue> findByName(String name);
}
