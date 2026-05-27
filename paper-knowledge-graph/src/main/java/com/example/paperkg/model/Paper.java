package com.example.paperkg.model;

import org.springframework.data.neo4j.core.schema.*;
import org.springframework.data.neo4j.core.schema.Relationship.Direction;

import java.util.ArrayList;
import java.util.List;

@Node("Paper")
public class Paper {

    @Id
    @GeneratedValue
    private Long id;

    private String paperId;
    private String title;
    private int year;
    private String abstractText;
    private String doi;
    private String s2Id;

    @Relationship(type = "AUTHORED_BY", direction = Direction.OUTGOING)
    private List<Author> authors = new ArrayList<>();

    @Relationship(type = "PUBLISHED_AT", direction = Direction.OUTGOING)
    private Venue venue;

    @Relationship(type = "CITES", direction = Direction.OUTGOING)
    private List<Paper> citations = new ArrayList<>();

    public Paper() {}

    public Paper(String paperId, String title, int year) {
        this.paperId = paperId;
        this.title = title;
        this.year = year;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getPaperId() { return paperId; }
    public void setPaperId(String paperId) { this.paperId = paperId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public int getYear() { return year; }
    public void setYear(int year) { this.year = year; }

    public String getAbstractText() { return abstractText; }
    public void setAbstractText(String abstractText) { this.abstractText = abstractText; }

    public String getDoi() { return doi; }
    public void setDoi(String doi) { this.doi = doi; }

    public String getS2Id() { return s2Id; }
    public void setS2Id(String s2Id) { this.s2Id = s2Id; }

    public List<Author> getAuthors() { return authors; }
    public void setAuthors(List<Author> authors) { this.authors = authors; }

    public Venue getVenue() { return venue; }
    public void setVenue(Venue venue) { this.venue = venue; }

    public List<Paper> getCitations() { return citations; }
    public void setCitations(List<Paper> citations) { this.citations = citations; }
}
