package com.example.paperkg.model;

import org.springframework.data.neo4j.core.schema.GeneratedValue;
import org.springframework.data.neo4j.core.schema.Id;
import org.springframework.data.neo4j.core.schema.Node;

@Node("Author")
public class Author {

    @Id
    @GeneratedValue
    private Long id;

    private String name;
    private String dblpPid;

    public Author() {}

    public Author(String name) {
        this.name = name;
    }

    public Author(String name, String dblpPid) {
        this.name = name;
        this.dblpPid = dblpPid;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDblpPid() { return dblpPid; }
    public void setDblpPid(String dblpPid) { this.dblpPid = dblpPid; }
}
