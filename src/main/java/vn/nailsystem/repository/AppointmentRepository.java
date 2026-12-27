package vn.nailsystem.repository;
import org.springframework.data.jpa.repository.JpaRepository;
import vn.nailsystem.model.Appointment;
import java.time.LocalDateTime;
import java.util.List;
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    List<Appointment> findByStartTimeBetweenOrderByStartTime(LocalDateTime from, LocalDateTime to);
    List<Appointment> findByStartTimeGreaterThanEqualAndStartTimeLessThanOrderByStartTime(LocalDateTime from, LocalDateTime to);
    List<Appointment> findByCustomerIdOrderByStartTimeDesc(Long customerId);
}
