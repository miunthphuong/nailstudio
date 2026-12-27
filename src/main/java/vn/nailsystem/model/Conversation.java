package vn.nailsystem.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "ai_conversations")
public class Conversation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    @Column(name = "tenant_id", nullable = false) public String tenantId = "nail-studio";
    public Long customerId;
    public String channel;
    @Column(length = 4000) public String transcript;
    public String intent;
    public String actionTaken;
    public String handoffStatus = "NONE";
    public LocalDateTime createdAt = LocalDateTime.now();

    public Conversation() {}
}
