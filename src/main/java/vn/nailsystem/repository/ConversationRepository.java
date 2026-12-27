package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.Conversation;
public interface ConversationRepository extends JpaRepository<Conversation, Long> {}
