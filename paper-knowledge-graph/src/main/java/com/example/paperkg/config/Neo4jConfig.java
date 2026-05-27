package com.example.paperkg.config;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.neo4j.core.Neo4jClient;

@Configuration
public class Neo4jConfig {

    @Bean
    CommandLineRunner createIndexes(Neo4jClient neo4jClient) {
        return args -> {
            neo4jClient.query("CREATE INDEX paper_paperId_idx IF NOT EXISTS FOR (p:Paper) ON (p.paperId)")
                    .run();
            neo4jClient.query("CREATE INDEX paper_year_idx IF NOT EXISTS FOR (p:Paper) ON (p.year)")
                    .run();
            neo4jClient.query("CREATE INDEX paper_title_idx IF NOT EXISTS FOR (p:Paper) ON (p.title)")
                    .run();
            neo4jClient.query("CREATE INDEX author_name_idx IF NOT EXISTS FOR (a:Author) ON (a.name)")
                    .run();
            neo4jClient.query("CREATE INDEX venue_name_idx IF NOT EXISTS FOR (v:Venue) ON (v.name)")
                    .run();
            neo4jClient.query("CREATE CONSTRAINT paper_id_unique IF NOT EXISTS FOR (p:Paper) REQUIRE p.paperId IS UNIQUE")
                    .run();
            neo4jClient.query("CREATE INDEX paper_s2Id_idx IF NOT EXISTS FOR (p:Paper) ON (p.s2Id)")
                    .run();
        };
    }
}
