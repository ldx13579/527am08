package com.example.paperkg.model;

import org.springframework.data.neo4j.core.schema.GeneratedValue;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;

@Node("Venue")
public class Venue {

    @Id
    @GeneratedValue
    private Long id;

    private String name;
    private String type; // CONFERENCE or JOURNAL
    private String dblpKey;

    public Venue() {}

    public Venue(String name, String type) {
        this.name = name;
        this.type = type;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getDblpKey() { return dblpKey; }
    public void setDblpKey(String dblpKey) { this.dblpKey = dblpKey; }
}
