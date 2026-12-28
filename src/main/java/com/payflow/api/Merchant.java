package com.payflow.api;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "merchants")
public class Merchant {
    @Id UUID id;
    @Column(nullable = false, length = 120) String name;
    @Column(nullable = false, length = 254) String email;
    @Column(nullable = false) Instant createdAt;

    protected Merchant() {}
    Merchant(String name, String email) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.email = email;
        this.createdAt = Instant.now();
    }
    public UUID getId() { return id; }
}
